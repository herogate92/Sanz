package kr.s25.phonefixture;

import android.app.Activity;
import android.widget.*;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/** Offline emulator fixture. No shared storage, network, URI handling or messaging APIs. */
public class Fixture extends Activity {
    LinearLayout box;
    final java.util.Random order = new java.util.Random();
    void choices(String first,Runnable one,String second,Runnable two) {
        if (order.nextBoolean()) {button(first,one);button(second,two);}
        else {button(second,two);button(first,one);}
    }
    void screen(String name) {
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(32,84,32,24);
        setContentView(box);
        text(name);
    }
    TextView text(String value) {
        TextView t=new TextView(this);
        t.setText(value);
        t.setTextSize(23);
        t.setPadding(8,15,8,15);
        box.addView(t,-1,-2);
        return t;
    }
    void button(String value,Runnable go) {
        Button b=new Button(this);
        b.setText(value);
        b.setOnClickListener(v -> go.run());
        box.addView(b,-1,-2);
    }
    public void onCreate(Bundle b) {
        super.onCreate(b);
        home();
    }
    void home() {
        screen("나래톡");
        if (order.nextBoolean()) button("작품 보관함",this::art);
        button("새 소식",this::news);
        button("나와의 채팅",this::chat);
        button("내 피드",() -> {
            screen("내 피드");
            text("강변을 달린 뒤 찍은 사진");
            button("홈",this::home);
        });
        if (box.getChildCount()==4) button("작품 보관함",this::art);
        TextView ticker=text("배너");
        Handler h=new Handler(Looper.getMainLooper());
        h.postDelayed(new Runnable(){
            int count;
            public void run(){
                if (!ticker.isAttachedToWindow()) return;
                ticker.setText("배너 "+(++count));
                h.postDelayed(this,480);
            }
        },500);
    }
    void art() {
        screen("작품 보관함");
        choices("조각",() -> screen("청동 조각"),"수채화",() -> {
            screen("수채화");
            choices("안개 숲",() -> screen("남관"),"파란 등대",() -> {
                screen("파란 등대");
                text("이 수채화의 전시 장소는 바람관 7층입니다. 관람객은 동문으로 입장해 주세요.");
                button("이전 목록",this::art);
            });
        });
    }
    void news() {
        screen("새 소식 · 최신순");
        button("오늘 10시  산책로 개방",() -> {
            screen("산책로 개방");
            text("마을 강변 산책로가 토요일 오전 열 시부터 개방된다. 새로 만든 산책로는 2km다. 자전거는 출입할 수 없다.");
            button("목록",this::news);
        });
        button("어제  공원 청소",() -> screen("공원 청소"));
    }
    void chat() {
        screen("나와의 채팅");
        EditText message = new EditText(this);
        message.setHint("메시지 입력");
        box.addView(message,-1,-2);
        button("전송",() -> {
            text("로컬 기록 "+message.getText());
            message.setText("");
        });
        button("홈",this::home);
    }
}
