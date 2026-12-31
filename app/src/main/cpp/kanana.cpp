// Offline, single-worker Kanana-2-o ASR. Only text is returned to the Kotlin router.
#include <jni.h>
#include <llama.h>
#include <ggml-backend.h>
#include <onnxruntime_cxx_api.h>
#include <sched.h>
#include <sys/mman.h>
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdio>
#include <fstream>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {
using namespace std;

// Both engines run serially on the dictation worker. On a small CPU set,
// filling every core stalls audio, rendering and the decoder's barriers.
int inferenceThreads() {
    cpu_set_t allowed{};
    if (sched_getaffinity(0,sizeof(allowed),&allowed) != 0) return 2;
    return clamp(CPU_COUNT(&allowed)-2,1,4);
}

void require(bool ok) {
    if (!ok) throw runtime_error("Kanana inference failed");
}

string path(JNIEnv *env, jstring s) {
    auto p = env->GetStringUTFChars(s,nullptr);
    require(p);
    string result(p);
    env->ReleaseStringUTFChars(s,p);
    return result;
}

struct Features {
    // Adjacent frequencies share an input sample. Keep them contiguous so the
    // compiler can vectorize without changing the summation order per bin.
    float filter[201][128], cosine[400][204]{}, sine[400][204]{};
    explicit Features(const string& file) {
        unique_ptr<FILE,decltype(&fclose)> f(fopen(file.c_str(),"rb"),fclose);
        require(f && fread(filter,1,sizeof(filter),f.get())==sizeof(filter));
        for(int k=0;k<=200;++k) for(int j=0;j<400;++j) {
            double a=2*M_PI*j/400, w=(1-cos(a))*.5;
            cosine[j][k]=w*cos(a*k);
            sine[j][k]=w*sin(a*k);
        }
    }
    // 25 ms Hann window, 10 ms hop, reflected edges and causal dynamic range.
    void compute(const vector<int16_t>& x, float* out, int stride, float* cache=nullptr) const {
        int n=x.size();
        // Only the stable, causal frames of this recording are reusable. The
        // right edge reflects samples which change when the next chunk arrives.
        const int stable=(n-200)/160+1;
        const int from=cache && cache[0]>0 && cache[0]<=stable ? int(cache[0]) : 0;
        float hi=from ? cache[1] : -10;
        for(int t=0;t<from;++t)
            for(int j=0;j<128;++j) out[stride*j+t]=cache[2+t*128+j];
        for(int t=from;t<n/160;++t) {
            float re[204]={},im[204]={},energy[128]={};
            for(int j=0;j<400;++j) {
                int i=abs(t*160+j-200);
                if(i>=n) i=2*n-2-i;
                float sample=x[i]/32768.f;
                for(int k=0;k<204;++k) {
                    re[k]+=cosine[j][k]*sample;
                    im[k]+=sine[j][k]*sample;
                }
            }
            for(int k=0;k<=200;++k) {
                float power=re[k]*re[k]+im[k]*im[k];
                for(int j=0;j<128;++j) energy[j]+=power*filter[k][j];
            }
            for(auto& v:energy) {
                v=log10f(max(1e-10f,v));
                hi=max(v,hi);
            }
            for(int j=0;j<128;++j) out[stride*j+t]=(max(energy[j],hi-8)+4)*.25f;
            if(cache && t<stable) {
                for(int j=0;j<128;++j) cache[2+t*128+j]=out[stride*j+t];
                cache[1]=hi;
                cache[0]=float(t+1);
            }
        }
    }
};

// Loading copies most weights into a CPU-specific layout but leaves the whole file
// resident. Drop those clean pages. The few still used in place are read again on demand.
void dropPages(const string& name) {
    ifstream maps("/proc/self/maps");
    for(string line;getline(maps,line);) {
        unsigned long from=0,to=0;
        if(line.size()>name.size() && line.compare(line.size()-name.size(),name.size(),name)==0 &&
           sscanf(line.c_str(),"%lx-%lx r--s",&from,&to)==2 && to>from)
            madvise(reinterpret_cast<void*>(from),to-from,MADV_DONTNEED);
    }
}

struct Recognizer {
    static constexpr int batchSize=128;
    bool primed=false;
    float confidence=NAN; // Mean log probability of the last complete transcript.
    Features features;
    Ort::Env env{ORT_LOGGING_LEVEL_ERROR,"sanz"};
    Ort::Session encoder{nullptr};
    unique_ptr<llama_model,decltype(&llama_model_free)> model{nullptr,llama_model_free};
    unique_ptr<llama_context,decltype(&llama_free)> ctx{nullptr,llama_free};

    Recognizer(const string& dir,const string& lib) : features(dir+"/filters.f32") {
        static once_flag init;
        call_once(init,[&](){
            llama_log_set([](ggml_log_level,const char*,void*){},nullptr);
            ggml_backend_load_all_from_path(lib.c_str());
            llama_backend_init();
        });
        const int threads=inferenceThreads();
        auto mp=llama_model_default_params();
        mp.n_gpu_layers=0;
        model.reset(llama_model_load_from_file((dir+"/K.gguf").c_str(),mp));
        require(model && llama_model_n_embd(model.get())==1280);
        dropPages("/K.gguf");
        auto p=llama_context_default_params();
        p.n_ctx=1024;
        p.n_batch=p.n_ubatch=batchSize;
        p.n_threads=min(3,threads);
        p.n_threads_batch=threads;
        ctx.reset(llama_init_from_model(model.get(),p));
        require(ctx!=nullptr);
        // The decoder has released its temporary pages before the encoder needs its own.
        Ort::SessionOptions opt;
        opt.SetIntraOpNumThreads(threads);
        opt.AddConfigEntry("session.intra_op.allow_spinning","0");
        // The arena keeps the original weights after they are repacked for this CPU,
        // roughly 400 MB. Return them to the system. Transcripts do not change.
        opt.DisableCpuMemArena();
        encoder=Ort::Session(env,(dir+"/audio.onnx").c_str(),opt);
    }
    Ort::Value encode(float* mel,int rows) {
        int64_t dims[]={1,128,rows*8};
        auto mem=Ort::MemoryInfo::CreateCpu(OrtArenaAllocator,OrtMemTypeDefault);
        auto tensor=Ort::Value::CreateTensor<float>(mem,mel,128*rows*8,dims,3);
        const char* inputs[]={"mel"},*outputs[]={"tokens"};
        auto tokens=encoder.Run(Ort::RunOptions{nullptr},inputs,&tensor,1,outputs,1);
        require(tokens[0].GetTensorTypeAndShapeInfo().GetElementCount()==rows*1280);
        return std::move(tokens[0]);
    }
    // Run the first lazy kernel setup during capture, once per loaded model.
    // No microphone data, transcript, or user history participates in this pass.
    void prime() {
        if(primed) return;
        primed=true;
        vector<float> zero(128*32);
        encode(zero.data(),4);
        auto c=ctx.get();
        unique_ptr<llama_batch_ext,decltype(&llama_batch_ext_free)> batch(
            llama_batch_ext_init(c),llama_batch_ext_free);
        auto b=batch.get();
        llama_pos pos=0;
        require(b && llama_batch_ext_add_token(b,0,128009)==0);
        require(llama_batch_ext_set_pos(b,0,&pos) && llama_batch_ext_set_output_logits(b,0,true));
        require(llama_process(c,LLAMA_PROCESS_TYPE_DECODE,b)==0);
        llama_synchronize(c);
        llama_memory_clear(llama_get_memory(c),true);
    }
    string recognize(const vector<int16_t>& samples,JNIEnv* jni,jobject job,jfloatArray prefix) {
        auto cancelled=jni->GetMethodID(jni->GetObjectClass(job),"getCancelled","()Z");
        require(cancelled);
        auto active=[&](){return !jni->CallBooleanMethod(job,cancelled);};
        confidence=NAN;
        if(!active()) return {};
        const int rows=(samples.size()/160+7)/8;
        vector<float> mel(128*rows*8);
        if(prefix) require(jni->GetArrayLength(prefix)>=2+128*int(samples.size()/160));
        auto cache=prefix ? jni->GetFloatArrayElements(prefix,nullptr) : nullptr;
        if(prefix && !cache) return {};
        features.compute(samples,mel.data(),rows*8,cache);
        if(cache) jni->ReleaseFloatArrayElements(prefix,cache,0);
        if(!active()) return {};
        auto tokens=encode(mel.data(),rows);
        primed=true;
        if(!active()) return {};
        // Fixed ASR prompt, no actions or tool handlers. No context across utterances.
        llama_token promptPrefix[]={128009,3043,198,128035};
        llama_token suffix[]={128037,119429,267,9449,301,2785,687,267,44499,13,128010,198,128009,105309,198,128032,273,128033,273};
        auto c=ctx.get();
        llama_memory_clear(llama_get_memory(c),true);
        // The text and audio belong to one sequence. Prompt them together and
        // only request logits at the end. Long clips still fit in 128-row chunks.
        unique_ptr<llama_batch_ext,decltype(&llama_batch_ext_free)> batch(
            llama_batch_ext_init(c),llama_batch_ext_free);
        auto b=batch.get();
        require(b!=nullptr);
        llama_pos position=0;
        int count=0;
        auto append=[&](int idx) {
            require(idx==count && llama_batch_ext_set_pos(b,idx,&position));
            ++position;
            ++count;
        };
        auto decode=[&](bool output) {
            if(output) require(llama_batch_ext_set_output_logits(b,count-1,true));
            require(llama_process(c,LLAMA_PROCESS_TYPE_DECODE,b)==0);
            llama_batch_ext_clear(b);
            count=0;
        };
        for(auto id:promptPrefix) append(llama_batch_ext_add_token(b,0,id));
        const float* audio=tokens.GetTensorData<float>();
        for(int i=0;i<rows+static_cast<int>(size(suffix));++i) {
            if(count==batchSize) {
                decode(false);
                if(!active()) return {};
            }
            if(i<rows) append(llama_batch_ext_add_embd(b,0,{audio+1280*i,1,1280}));
            else append(llama_batch_ext_add_token(b,0,suffix[i-rows]));
        }
        if(!active()) return {};
        decode(true);
        auto vocab=llama_model_get_vocab(model.get());
        string text;
        float certainty=0;
        for(int i=0;i<128 && active();++i) {
            auto logits=llama_get_logits_ith(c,-1);
            require(logits);
            llama_token id=max_element(logits,logits+llama_vocab_n_tokens(vocab))-logits;
            float total=0;
            for(int j=0,n=llama_vocab_n_tokens(vocab);j<n;++j) total+=expf(logits[j]-logits[id]);
            certainty-=logf(total);
            if(id==128010 || llama_vocab_is_eog(vocab,id)) {
                confidence=certainty/(i+1);
                return text;
            }
            char piece[1024];
            int n=llama_token_to_piece(vocab,id,piece,sizeof(piece),0,false);
            require(n>=0);
            text.append(piece,n);
            append(llama_batch_ext_add_token(b,0,id));
            decode(true);
        }
        return {}; // Never pass a truncated command to the app.
    }
};
unique_ptr<Recognizer> engine;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_kr_s25_hanmadi_KananaNative_prepare(JNIEnv* env,jobject,jstring dir,jstring lib) {
    try {
        if(!engine) engine=make_unique<Recognizer>(path(env,dir),path(env,lib));
        return JNI_TRUE;
    } catch(...) { return JNI_FALSE; }
}

static jbyteArray transcribe(JNIEnv* env,jbyteArray wave,jobject job,jfloatArray prefix) {
    try {
        require(engine && wave && job);
        int n=env->GetArrayLength(wave)-44;
        require(n>=6400 && n<=384000 && n%2==0);
        vector<int16_t> samples(n/2);
        env->GetByteArrayRegion(wave,44,n,reinterpret_cast<jbyte*>(samples.data()));
        if(env->ExceptionCheck()) return nullptr;
        auto text=engine->recognize(samples,env,job,prefix);
        if(env->ExceptionCheck()) return nullptr;
        auto result=env->NewByteArray(text.size());
        if(result) env->SetByteArrayRegion(result,0,text.size(),reinterpret_cast<const jbyte*>(text.data()));
        return result;
    } catch(...) { return nullptr; }
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_kr_s25_hanmadi_KananaNative_transcribe(JNIEnv* env,jobject,jbyteArray wave,jobject job) {
    return transcribe(env,wave,job,nullptr);
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_kr_s25_hanmadi_KananaNative_transcribePrefix(JNIEnv* env,jobject,jbyteArray wave,jobject job,jfloatArray prefix) {
    return transcribe(env,wave,job,prefix);
}
extern "C" JNIEXPORT jfloat JNICALL
Java_kr_s25_hanmadi_KananaNative_confidence(JNIEnv*,jobject) { return engine ? engine->confidence : NAN; }
extern "C" JNIEXPORT void JNICALL
Java_kr_s25_hanmadi_KananaNative_prime(JNIEnv*,jobject) {
    // Optional optimization. A normal decode always starts from cleared memory.
    try { if(engine) engine->prime(); } catch(...) {}
}
extern "C" JNIEXPORT void JNICALL
Java_kr_s25_hanmadi_KananaNative_close(JNIEnv*,jobject) { engine.reset(); }
