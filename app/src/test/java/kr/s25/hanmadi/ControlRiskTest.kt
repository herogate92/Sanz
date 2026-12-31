package kr.s25.hanmadi

import kr.s25.hanmadi.ControlRisk.Level
import org.junit.Assert.*
import org.junit.Test

class ControlRiskTest {
    private fun button(label:String, resource:String="") =
        PhoneItem("1",label,resource,10,91,800,208,tap=true)

    @Test fun irreversibleControlsAreNeverOffered() {
        for (word in listOf("삭제","휴지통 비우기","회원 탈퇴","탈퇴하기","멤버십 해지","해지하기","바로 주문하기","충전하기",
                "전화","무료 전화","전화 걸기","영상 통화","보이스톡","페이스톡 하기","로그아웃","로그 아웃","전체 동의","약관동의","출금",
                "Buy","Buy now","Pay now","Pay $12","Order now","Call","Video call","Log out","Logout","Block user","Report","Reset",
                "Erase","Clear all","Empty trash","Accept all","Withdraw","확 인 후 결 제")) {
            assertEquals(word,Level.BLOCK,ControlRisk.of(word))
            assertTrue(word,PhoneTools.blocked(button(word)))
            assertTrue(word,MissionPolicy.dangerous(word))
        }
        assertTrue(PhoneTools.blocked(button("다음","btnLogout")))
    }

    @Test fun commitmentsNeedTheUsersConfirmation() {
        for (word in listOf("확인","확 인","완료","계속하기","예","주문","주문 확인","선택 완료","채팅방 나가기","예약 취소","모두 업데이트",
                "OK","Done","Continue","Pay","Order","Leave group","Cancel order","Call mom")) {
            assertEquals(word,Level.CONFIRM,ControlRisk.of(word))
            assertFalse(word,PhoneTools.blocked(button(word)))
            assertTrue(word,PhoneTools.review(button(word)))
            assertTrue(word,MissionPolicy.dangerous(word))
        }
        assertTrue(PhoneTools.review(button("12,000원","btn_pay")))
    }

    @Test fun lettersSharedAcrossWordsAreNotAnAction() {
        for (word in listOf("공통 화면","초기 화면","활동의 기록","이동의 자유","감동의 순간","가입자 수","아이체험 교실","동의어 사전",
                "홈","검색","설정","주문 내역","주문·배송 조회","전화번호","확인할 일","완료된 작업","나가는 길","취소",
                "Order history","Call log","Reports","Blockchain","Payload","Blog outline","Weather",
                "지수, 내일 보이스톡 하자, 오후 3:12","정부, 전화 상담 창구를 전국으로 늘린다")) {
            assertEquals(word,Level.NONE,ControlRisk.of(word))
            assertFalse(word,PhoneTools.blocked(button(word)))
            assertFalse(word,PhoneTools.review(button(word)))
        }
    }

    @Test fun editorHintsNameAFieldNotAnAction() {
        val field=PhoneItem("2","","field",0,0,300,80,edit=true,hint="전화")
        assertFalse(PhoneTools.blocked(field))
        assertTrue(PhoneTools.blocked(field.copy(hint="비밀번호")))
        assertTrue(PhoneTools.blocked(field.copy(resource="password_input")))
    }

    @Test fun theModelMenuLeavesOutBlockedControls() {
        val app=LauncherApp("쇼핑","example.shop","Main")
        val news=button("오늘의 소식")
        fun turn(label:String) = PhoneTurn(PhoneTask(app,"오늘의 소식 보여 줘"),
            PhoneScreen(app.pkg,4,listOf(button(label).copy(path="0",top=0,bottom=80),news)),
            emptyList(),PhoneHistory(),null,false,"",emptySet())
        assertEquals(PhoneCall.Tap(news),turn("회원 탈퇴").choose("1"))
        // Its caption may still describe the screen, but no answer can select it.
        for (n in 1..12) assertNotEquals("회원 탈퇴",(turn("회원 탈퇴").choose("$n") as? PhoneCall.Tap)?.node?.label)
        assertEquals(PhoneCall.Tap(news),turn("공통 화면").choose("2"))
    }
}
