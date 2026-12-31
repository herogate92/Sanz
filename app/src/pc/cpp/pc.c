#include <freerdp/config.h>
#include <freerdp/freerdp.h>
#include <freerdp/client.h>
#include <freerdp/client/cmdline.h>
#include <freerdp/assistance.h>
#include <freerdp/gdi/gdi.h>
#include <freerdp/client/encomsp.h>
#include <freerdp/input.h>
#include <freerdp/version.h>
#include <winpr/synch.h>
#include <stdio.h>
#include <unistd.h>
#include <string.h>
#include <time.h>
#include <stdlib.h>

#include <jni.h>
#include <openssl/provider.h>
#include <dlfcn.h>
#include <freerdp/scancode.h>

// All calls, including rendering callbacks, are owned by the session thread.
#define API(name) JNICALL Java_kr_s25_hanmadi_pc_PcNative_##name
static rdpContext* desk;
static int connected;
static unsigned frames;
static BOOL begin(rdpContext* c) {
 c->gdi->primary->hdc->hwnd->invalid->null=TRUE;
 return TRUE;
}
static BOOL end(rdpContext* c) {
 if (!c->gdi->primary->hdc->hwnd->invalid->null) {frames++;}
 return TRUE;
}
static BOOL resize(rdpContext* c) {
 UINT32 w=freerdp_settings_get_uint32(c->settings, FreeRDP_DesktopWidth);
 UINT32 h=freerdp_settings_get_uint32(c->settings, FreeRDP_DesktopHeight);
 if (!w || !h || (uint64_t)w*h>33554432) return FALSE;
 return gdi_resize(c->gdi,w,h);
}
static BOOL pre(freerdp* inst) {
 return PubSub_SubscribeChannelConnected(inst->context->pubSub,freerdp_client_OnChannelConnectedEventHandler)>=0 &&
 PubSub_SubscribeChannelDisconnected(inst->context->pubSub,freerdp_client_OnChannelDisconnectedEventHandler)>=0;
}
static BOOL post(freerdp* inst) {
 rdpSettings* cfg=inst->context->settings;
 if ((uint64_t)freerdp_settings_get_uint32(cfg,FreeRDP_DesktopWidth)*
    freerdp_settings_get_uint32(cfg,FreeRDP_DesktopHeight)>33554432) return FALSE;
 if (!gdi_init(inst, PIXEL_FORMAT_BGRA32)) return FALSE;
 rdpContext* c=inst->context;
 c->update->BeginPaint=begin;
 c->update->EndPaint=end;
 c->update->DesktopResize=resize;
 return TRUE;
}
static void done(freerdp* inst) {
 gdi_free(inst);
}
static BOOL init(freerdp* inst,rdpContext* ctx) {
 inst->PreConnect=pre;inst->PostConnect=post;inst->PostDisconnect=done;
 return TRUE;
}

static void release_session(void) {
 if (!desk) return;
 if (connected) freerdp_disconnect(desk->instance);
 freerdp_client_stop(desk);
 freerdp_client_context_free(desk);
 desk=NULL;
 frames=connected=0;
}

static int join(const char* ticket,const char* host,const char* pass,const char* pin) {
 // The Android package extracts only files named lib*.so. Register the packaged
 // OpenSSL provider directly, with no code loaded from a writable directory.
 static OSSL_PROVIDER *normal=NULL,*legacy=NULL;
 if(!normal) normal=OSSL_PROVIDER_load(NULL,"default");
 if(!legacy){
   void* mod=dlopen("libsanzlegacy.so",RTLD_NOW|RTLD_LOCAL);
   if(!mod)return 11;
   OSSL_provider_init_fn* factory=(OSSL_provider_init_fn*)dlsym(mod,"OSSL_provider_init");
   if(!factory || !OSSL_PROVIDER_add_builtin(NULL,"legacy",factory))return 12;
   legacy=OSSL_PROVIDER_load(NULL,"legacy");
 }
 if(!normal||!legacy)return 13;
 if (desk || strlen(pin)!=64 || strlen(pass)>64 || strlen(host)>15) return 1;
 RDP_CLIENT_ENTRY_POINTS ep={0};
 ep.Version=RDP_CLIENT_INTERFACE_VERSION;
 ep.Size=sizeof(ep);
 ep.ContextSize=sizeof(rdpClientContext);
 ep.ClientNew=init;
 desk=freerdp_client_context_new(&ep);
 if (!desk) return 2;
 rdpSettings* s=desk->settings;
 char cert[80],target[64];
 snprintf(target,sizeof(target),"/v:%s",host);
 snprintf(cert,sizeof(cert),"sha256:%s",pin);
 char* args[]={"sanz",target,"/auto-request-control","-clipboard","/audio-mode:2",
               "-auto-reconnect","/u:SANZ-Gemma","/sec:tls",NULL};
 int rc=freerdp_client_settings_parse_command_line(s,8,args,FALSE);
 if(rc!=0) return 40;
 rdpAssistanceFile* file=freerdp_assistance_file_new();
 if(!file)return 41;
 rc=freerdp_assistance_parse_file(file,ticket,pass);
 BOOL valid=rc>=0 && freerdp_assistance_populate_settings_from_assistance_file(file,s);
 freerdp_assistance_file_free(file);
 if(rc<0)return 42;
 if(!valid || !freerdp_settings_get_bool(s,FreeRDP_RemoteAssistanceMode))return 43;
 unsigned n=freerdp_settings_get_uint32(s,FreeRDP_TargetNetAddressCount);
 const char*const* addresses=freerdp_settings_get_pointer(s,FreeRDP_TargetNetAddresses);
 const UINT32* ports=freerdp_settings_get_pointer(s,FreeRDP_TargetNetPorts);
 UINT32 port=0;
 if(!addresses || !ports) return 5;
 for(unsigned i=0;i<n;i++) if(addresses[i] && strcmp(addresses[i],host)==0) port=ports[i];
 if(!port || port>65535) return 5;
 if(!freerdp_settings_set_pointer_len(s,FreeRDP_TargetNetAddresses,NULL,0) ||
    !freerdp_settings_set_string(s,FreeRDP_ServerHostname,host) ||
    !freerdp_settings_set_uint32(s,FreeRDP_ServerPort,port) ||
    !freerdp_settings_set_string(s,FreeRDP_Username,"SANZ-Gemma") ||
    !freerdp_settings_set_string(s,FreeRDP_CertificateAcceptedFingerprints,cert) ||
    !freerdp_settings_set_bool(s,FreeRDP_AutoDenyCertificate,TRUE) ||
    !freerdp_settings_set_bool(s,FreeRDP_RedirectClipboard,FALSE) ||
    !freerdp_settings_set_bool(s,FreeRDP_AutoReconnectionEnabled,FALSE)) return 6;
 if(freerdp_client_start(desk)!=0) return 7;
 desk->instance->AuthenticateEx=NULL;
 if(!freerdp_connect(desk->instance)) return 8;
 connected=1;
 return 0;
}

JNIEXPORT jint API(open)(JNIEnv* env,jobject self,jstring file,jstring addr,jstring pass,jstring cert) {
 const char *f=(*env)->GetStringUTFChars(env,file,NULL);
 const char *a=(*env)->GetStringUTFChars(env,addr,NULL);
 const char *p=(*env)->GetStringUTFChars(env,pass,NULL);
 const char *s=(*env)->GetStringUTFChars(env,cert,NULL);
 int rc=(f&&a&&p&&s)?join(f,a,p,s):9;
 if(s) (*env)->ReleaseStringUTFChars(env,cert,s);
 if(p) (*env)->ReleaseStringUTFChars(env,pass,p);
 if(a) (*env)->ReleaseStringUTFChars(env,addr,a);
 if(f) (*env)->ReleaseStringUTFChars(env,file,f);
 if(rc && rc!=1) release_session();
 return rc;
}

JNIEXPORT void API(close)(JNIEnv* env,jobject self) {
 release_session();
}

JNIEXPORT jlong API(pump)(JNIEnv* env,jobject self) {
 if(!connected || freerdp_shall_disconnect_context(desk))return -1;
 HANDLE h[64]={0};
 DWORD n=freerdp_get_event_handles(desk,h,64);
 if(!n || WaitForMultipleObjects(n,h,FALSE,20)==WAIT_FAILED || !freerdp_check_event_handles(desk))return -1;
 if(!frames || !desk->gdi)return 0;
 rdpGdi* g=desk->gdi;
 return (((jlong)frames&0x7fffffff)<<32)|((jlong)g->width<<16)|g->height;
}

// Copy only the sampled pixels used by a preview or the approved image candidates.
JNIEXPORT jintArray API(pixels)(JNIEnv* env,jobject self,jint x,jint y,jint w,jint h,jint scale) {
 rdpGdi* g=connected ? desk->gdi : NULL;
 if(!g || !g->primary_buffer || x<0 || y<0 || w<=0 || h<=0 || scale<1 ||
    (int64_t)x+w>g->width || (int64_t)y+h>g->height || scale>w || scale>h) return NULL;
 int cw=w/scale,ch=h/scale;
 if((int64_t)cw*ch>2500000)return NULL;
 jintArray out=(*env)->NewIntArray(env,cw*ch);
 if(!out)return NULL;
 jint* buf=(*env)->GetPrimitiveArrayCritical(env,out,NULL);
 if(!buf)return NULL;
 for(int j=0;j<ch;j++){
   const uint32_t* row=(const uint32_t*)(g->primary_buffer+(size_t)(y+j*scale)*g->stride);
   for(int i=0;i<cw;i++)buf[j*cw+i]=row[x+i*scale]|0xff000000u;
 }
 (*env)->ReleasePrimitiveArrayCritical(env,out,buf,0);
 return out;
}

JNIEXPORT jboolean API(click)(JNIEnv* env,jobject self,jint x,jint y) {
 if(!connected || !desk->gdi || x<0 || y<0 || x>=desk->gdi->width || y>=desk->gdi->height)return JNI_FALSE;
 rdpInput* input=desk->input;
 if(!freerdp_input_send_mouse_event(input,PTR_FLAGS_MOVE,x,y))return JNI_FALSE;
 BOOL down=freerdp_input_send_mouse_event(input,PTR_FLAGS_BUTTON1|PTR_FLAGS_DOWN,x,y);
 BOOL up=freerdp_input_send_mouse_event(input,PTR_FLAGS_BUTTON1,x,y);
 return down && up;
}

// A short digit string only. No shortcuts, command keys, paste or submit.
JNIEXPORT jboolean API(typeDigits)(JNIEnv* env,jobject self,jstring text) {
 if(!connected)return JNI_FALSE;
 jsize n=(*env)->GetStringLength(env,text);
 if(n<1 || n>8)return JNI_FALSE;
 jchar v[8];
 (*env)->GetStringRegion(env,text,0,n,v);
 for(int i=0;i<n;i++)if(v[i]<'0'||v[i]>'9')return JNI_FALSE;
 for(int i=0;i<n;i++){
   UINT32 sc=v[i]=='0' ? RDP_SCANCODE_KEY_0 : RDP_SCANCODE_KEY_1+v[i]-'1';
   BOOL down=freerdp_input_send_keyboard_event_ex(desk->input,TRUE,FALSE,sc);
   BOOL up=freerdp_input_send_keyboard_event_ex(desk->input,FALSE,FALSE,sc);
   if(!down||!up)return JNI_FALSE;
 }
 return JNI_TRUE;
}

static BOOL tap_key(UINT32 key) {
 BOOL down=freerdp_input_send_keyboard_event_ex(desk->input,TRUE,FALSE,key);
 BOOL up=freerdp_input_send_keyboard_event_ex(desk->input,FALSE,FALSE,key);
 return down && up;
}

// Narrow verb set for the visual Notepad workflow. No key codes from the model.
JNIEXPORT jboolean API(noteKey)(JNIEnv* env,jobject self,jint verb) {
 if(!connected || !desk->input)return JNI_FALSE;
 if(verb==1 || verb==4){
  BOOL ctrl=freerdp_input_send_keyboard_event_ex(desk->input,TRUE,FALSE,RDP_SCANCODE_LCONTROL);
  BOOL key=ctrl && tap_key(verb==1 ? RDP_SCANCODE_ESCAPE : RDP_SCANCODE_KEY_N);
  BOOL up=freerdp_input_send_keyboard_event_ex(desk->input,FALSE,FALSE,RDP_SCANCODE_LCONTROL);
  return key && up;
 }
 if(verb==2){
  const UINT32 query[]={RDP_SCANCODE_KEY_N,RDP_SCANCODE_KEY_O,RDP_SCANCODE_KEY_T,
                        RDP_SCANCODE_KEY_E,RDP_SCANCODE_KEY_P,RDP_SCANCODE_KEY_A,RDP_SCANCODE_KEY_D,
                        RDP_SCANCODE_OEM_PERIOD,RDP_SCANCODE_KEY_E,RDP_SCANCODE_KEY_X,RDP_SCANCODE_KEY_E};
  for(size_t i=0;i<sizeof(query)/sizeof(query[0]);i++){
   if(!tap_key(query[i]))return JNI_FALSE;
  }
  return JNI_TRUE;
 }
 if(verb==3)return tap_key(RDP_SCANCODE_RETURN);
 return JNI_FALSE;
}

// A single reviewed line in NFC. No control characters, paste or final Enter.
JNIEXPORT jboolean API(noteLine)(JNIEnv* env,jobject self,jstring text) {
 if(!connected || !desk->input)return JNI_FALSE;
 jsize n=(*env)->GetStringLength(env,text);
 if(n<1 || n>80)return JNI_FALSE;
 jchar v[80];
 (*env)->GetStringRegion(env,text,0,n,v);
 BOOL korean=FALSE;
 for(jsize i=0;i<n;i++){
  UINT16 c=v[i];
  if(c>=0xac00 && c<=0xd7a3) korean=TRUE;
  else if(!(c>='0' && c<='9') && !(c>='A' && c<='Z') && !(c>='a' && c<='z') &&
          !(c>0 && c<=127 && strchr(" .,!?()-",c)))return JNI_FALSE;
 }
 if(!korean)return JNI_FALSE;
 for(jsize i=0;i<n;i++){
  BOOL down=freerdp_input_send_unicode_keyboard_event(desk->input,0,v[i]);
  BOOL up=freerdp_input_send_unicode_keyboard_event(desk->input,KBD_FLAGS_RELEASE,v[i]);
  if(!down||!up)return JNI_FALSE;
 }
 return JNI_TRUE;
}
