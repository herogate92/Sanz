package kr.s25.phonefixture;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.Intent;
import android.os.*;
import android.view.accessibility.*;
import java.util.*;
import static android.os.SystemClock.sleep;

/** Only in the disposable emulator, with fixed scenarios and no external communications. */
public class Probe extends Instrumentation {
    static final String SANZ="kr.s25.hanmadi", FIX="kr.s25.phonefixture";
    String target=FIX;
    UiAutomation u;
    Bundle options;
    long started;
    public void onCreate(Bundle extras){ super.onCreate(extras); options=extras; start(); }
    void note(String s) {
        Bundle data = new Bundle();
        String line = (SystemClock.elapsedRealtime()-started)/1000+"s "+s;
        data.putString("stream",line+"\n");
        android.util.Log.i("SanzQA",line);
        sendStatus(1,data);
    }
    String label(AccessibilityNodeInfo node) {
        return Objects.toString(node.getText(),Objects.toString(node.getContentDescription(),"")).trim();
    }
    AccessibilityNodeInfo find(AccessibilityNodeInfo n,String word) {
        if (n==null || !n.isVisibleToUser() || n.isPassword() || !SANZ.contentEquals(Objects.toString(n.getPackageName(),""))) return null;
        if (word.equals("@") ? n.isEditable() : label(n).equals(word)) return n;
        for(int i=0;i<n.getChildCount();i++) {
            AccessibilityNodeInfo x=find(n.getChild(i),word);
            if(x!=null)return x;
        }
        return null;
    }
    String view(AccessibilityNodeInfo n) {
        if(n==null || !n.isVisibleToUser() || n.isPassword())return "";
        StringBuilder out = new StringBuilder(label(n));
        for(int i=0;i<n.getChildCount();i++){
            String s=view(n.getChild(i));
            if(!s.isEmpty())out.append(" ").append(s);
        }
        return out.toString().trim().replace('\n',' ');
    }
    String current(boolean overlay){
        StringBuilder out=new StringBuilder();
        for(AccessibilityWindowInfo w:u.getWindows()){
            AccessibilityNodeInfo r=w.getRoot();
            if(r==null)continue;
            if(overlay != (w.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY))continue;
            if(SANZ.equals(r.getPackageName()) || target.equals(r.getPackageName()))out.append(view(r)).append(" ");
        }
        return out.toString();
    }
    AccessibilityNodeInfo await(String word,int seconds){
        for(int i=0;i<seconds*4;i++) {
            AccessibilityNodeInfo n=find(u.getRootInActiveWindow(),word);
            if(n!=null)return n;
            sleep(250);
        }
        throw new IllegalStateException("missing "+word+" "+current(false));
    }
    void tap(AccessibilityNodeInfo n){
        while(n!=null&&!n.isClickable())n=n.getParent();
        if(n==null||!n.performAction(AccessibilityNodeInfo.ACTION_CLICK))throw new IllegalStateException("no button");
        sleep(300);
    }
    void type(String s){
        Bundle b=new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,s);
        if(!await("@",8).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b))throw new IllegalStateException("type");
        sleep(300);
    }
    void ask(String text) {
        type(text);
        tap(await("명령 확인",4));
        note(text);
    }
    void dialogue(String op) {
        if (op.equals("timer")) {
            ask("타이머가 어디 있어?");
            await("그럼 스톱워치는?",5);
            ask("그럼 그거 열어 줘");
            await("시계 · 타이머",6);
            await("내 루틴에 저장됨",6);
        } else if (op.equals("sensitive")) {
            ask("나래톡에서 다운로드 눌러 줘");
            await("조작 시작",12);
            if (!current(false).contains(FIX)) throw new IllegalStateException("wrong review target");
        } else if (op.equals("why")) {
            ask("하늘은 왜 파랗게 보여?");
            await("더 쉽게 설명해 줘",65);
            String answer=current(false);
            if (answer.contains("작업 검토") || answer.contains("조작 시작") || answer.contains("조작할 앱 선택"))
                throw new IllegalStateException("explanation opened an app review");
        } else if (op.equals("topic")) {
            ask("오늘 뉴스 좀 알려 줘");
            tap(await("경제 쪽으로",5));
            await("조작할 앱 선택",5);
            type("나래톡");
            tap(await(FIX,5)); // The search field also displays the query.
            await("오늘 경제 뉴스 검색해 줘",5);
            if ("true".equals(options.getString("auto"))) {
                tap(await("요청 보내기",5));
                for(int k=0;k<60;k++) {
                    if(current(false).contains("조작 시작")) throw new IllegalStateException("second approval after selection");
                    AccessibilityNodeInfo focus=u.getRootInActiveWindow();
                    if (focus!=null && FIX.equals(focus.getPackageName()) && current(true).contains("중지")) {
                        pressOverlay("중지");
                        note("selected target started immediately and stopped");
                        note("PASS topic");
                        return;
                    }
                    sleep(100);
                }
                throw new IllegalStateException("selected app not opened");
            }
            tap(await("작업 확인",5));
            await("조작 시작",6);
            if (!current(false).contains(FIX)) throw new IllegalStateException("wrong target");
        } else if (op.equals("query")) {
            ask("유튜브에서 고양이 검색해 줘");
            await("조작 시작",65);
            ask("이번에는 강아지로 바꿔 줘");
            await("YouTube 검색",8);
            if (!current(false).contains("‘강아지’")) throw new IllegalStateException("missing replacement");
        } else {
            ask("잠깐 수다 떨자");
            tap(await("산책하고 싶어",5));
            ask("한 줄로 요약해 줘");
            await("더 쉽게 설명해 줘",75);
        }
        if (!current(true).trim().isEmpty()) throw new IllegalStateException("unexpected phone session");
        note(current(false));
        note("PASS "+op);
    }
    void runTest() {
        String op=options.getString("case","chat");
        boolean chat=op.equals("chat")||op.equals("cancel");
        boolean steer=op.equals("steer");
        boolean dock=op.equals("dock");
        String goal=chat?"나래톡에서 나에게 안녕 보내 줘":op.equals("feed")||steer?"나래톡 실행해서 내 피드 보여 줘":"나래톡에서 가장 최근 뉴스 요약해 줘";
        if (op.equals("art")) goal="나래톡 작품 보관함에서 수채화 파란 등대의 전시 장소를 알려 줘";
        if (op.equals("files")) {
            target="com.google.android.documentsui";
            goal="Files 앱에서 왼쪽 탐색 메뉴를 열고 Images 폴더로 이동해 줘";
        }
        if (op.equals("clock")) {
            target="com.google.android.deskclock";
            goal="Clock 앱에서 Stopwatch 탭을 열어 줘";
        }
        getContext().startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(SANZ,SANZ+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        sleep(1100);
        if (op.equals("timer") || op.equals("query") || op.equals("dialogue") || op.equals("topic") ||
            op.equals("why") || op.equals("sensitive")) {
            dialogue(op);
            return;
        }
        ask(goal);
        boolean automatic="true".equals(options.getString("auto"));
        if (!automatic) {
            AccessibilityNodeInfo start=await("조작 시작",65);
            String proposal=current(false);
            note(proposal);
            if(!proposal.contains(target))throw new IllegalStateException("wrong app");
            tap(start);
        } else {
            long deadline=SystemClock.elapsedRealtime()+65000;
            while(SystemClock.elapsedRealtime()<deadline && !current(true).contains("중지")) {
                if(current(false).contains("조작 시작"))throw new IllegalStateException("unexpected start review");
                sleep(100);
            }
            if(!current(true).contains("중지"))throw new IllegalStateException("missing automatic start");
            note("automatic start without approval tap");
        }
        if (dock) {
            sleep(400);
            if (!current(true).contains("작업 메뉴 펼치기")) throw new IllegalStateException("bar not compact");
            pressOverlay("작업 메뉴 펼치기");
            pressOverlay("일시정지");
            if (!current(true).contains("계속")) throw new IllegalStateException("pause failed");
            pressOverlay("작업 메뉴 접기");
            if (!current(true).contains("중지") || current(true).contains("새 지시"))
                throw new IllegalStateException("compact controls");
            note("paused and folded");
            sleep(3500);
            pressOverlay("작업 메뉴 펼치기");
            pressOverlay("계속");
            pressOverlay("작업 메뉴 접기");
            pressOverlay("중지");
            sleep(500);
            if (!current(true).trim().isEmpty()) throw new IllegalStateException("overlay left after stop");
            note("PASS dock");
            return;
        }
        String old="";
        boolean typed=false, approved=false, changed=false;
        long launch=SystemClock.elapsedRealtime();
        while(SystemClock.elapsedRealtime()-launch<180000){
            String now=current(true), actual=current(false);
            AccessibilityNodeInfo active=u.getRootInActiveWindow();
            long elapsed=SystemClock.elapsedRealtime()-launch;
            if(!target.equals(active==null?null:active.getPackageName()) && elapsed>2500)
                throw new IllegalStateException("lost app");
            String state = now.replaceAll(" · [0-9]+초","");
            if (!state.equals(old)) {
                note(state+" | "+actual);
                old=state;
            }
            if (actual.contains("로컬 기록") && !approved) throw new IllegalStateException("premature send");
            if (steer && !changed && now.contains("작업 메뉴 펼치기") && !now.contains("이어서 요청")) {
                pressOverlay("작업 메뉴 펼치기");
                continue;
            }
            if (steer && !changed && now.contains("다음 동작 판단 중")) {
                pressOverlay("새 지시");
                note("steering before the first action");
                await("계속하기",5);
                type("나와의 채팅 열어 줘");
                tap(await("계속하기",4));
                sleep(700);
                changed=true;
                continue;
            }
            if(chat && !typed && now.contains("입력할 곳") && now.contains("입력할 글 안녕 취소") && actual.contains("나와의 채팅")){
                if (automatic) {
                    pressOverlay("접기");
                    String folded=current(true);
                    if (!folded.contains("펼치기") || folded.contains("입력할 글") || current(false).contains("안녕"))
                        throw new IllegalStateException("card did not fold safely");
                    pressOverlay("펼치기");
                    if (!current(true).contains("입력할 글 안녕 취소")) throw new IllegalStateException("approval lost");
                    note("folded and restored without input");
                }
                pressOverlay("입력"); typed=true;
            } else if(chat && typed && !approved && now.contains("전송할 글 안녕 취소") && actual.contains("안녕")){
                if(op.equals("cancel")){
                    pressOverlay("취소"); sleep(1500);
                    if(current(false).contains("로컬 기록"))throw new IllegalStateException("sent on cancel");
                    note("PASS cancel");return;
                }
                pressOverlay("전송"); approved=true;
            } else if(now.contains("이어서 요청")){
                if(now.contains("진행 방법 확인")) throw new IllegalStateException("agent requested help");
                if(op.equals("clock") && !(actual.contains("Stopwatch") && actual.contains("Start") && actual.contains("0")))
                    throw new IllegalStateException("stopwatch missing");
                if(op.equals("files") && (!actual.contains("Images") || actual.contains("Downloads")))
                    throw new IllegalStateException("Images folder missing");
                if(op.equals("art") && (!actual.contains("바람관")||!now.contains("바람관")||!now.contains("7층")))
                    throw new IllegalStateException("answer not grounded in exhibit screen");
                if (chat && !actual.contains("로컬 기록 안녕"))throw new IllegalStateException("message missing");
                if (op.equals("feed") && !actual.contains("강변을 달린")) throw new IllegalStateException("feed missing");
                if (steer && (!changed || !actual.contains("메시지 입력"))) throw new IllegalStateException("old command executed");
                if (op.equals("news") && (!actual.contains("산책로가 토요일") ||
                    !now.contains("산책로가 토요일") || !now.contains("자전거는 출입할 수 없다")))
                    throw new IllegalStateException("summary missing");
                note("PASS "+op);
                return;
            }
            if (now.trim().isEmpty() && elapsed>3800)throw new IllegalStateException("ended "+actual);
            sleep(steer && !changed ? 35 : 450);
        }
        throw new IllegalStateException("timeout");
    }
    void pressOverlay(String label){
        for(AccessibilityWindowInfo w:u.getWindows())if(w.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY){
            AccessibilityNodeInfo n=find(w.getRoot(),label);
            if(n!=null){tap(n);return;}
        }
        throw new IllegalStateException("no overlay "+label);
    }
    public void onStart(){
        started=SystemClock.elapsedRealtime();
        try {
            if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new IllegalStateException("emulator only");
            u=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityServiceInfo cfg=u.getServiceInfo();
            cfg.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            u.setServiceInfo(cfg);
            runTest();
            finish(Activity.RESULT_OK,new Bundle());
        } catch(Throwable t){note("FAIL "+t);finish(0,new Bundle());}
    }
}
