package dev.fullauto.mobile;

import android.widget.*;
import static dev.fullauto.mobile.MainActivity.*;

final class LoginSteps {
    private final MainActivity a;
    private final Runnable home,verify,dismiss;
    private final LinearLayout body;
    private boolean guided;
    private int stage=1;

    LoginSteps(MainActivity a,Runnable home,Runnable verify,Runnable dismiss) {
        this.a=a;
        this.home=home;
        this.verify=verify;
        this.dismiss=dismiss;
        body=a.column(0);
    }

    void attach(LinearLayout header,boolean guided) {
        this.guided=guided;
        header.addView(body);
        render();
    }

    void signedIn() {
        if (guided && stage==1) {stage=2;render();}
    }

    void retry() {
        if (guided) {stage=1;render();}
    }

    private void render() {
        body.removeAllViews();
        if (guided) {
            LinearLayout line=a.row();
            String instruction=switch(stage) {
                case 1 -> "STOVE에 로그인하세요.";
                case 2 -> "‘샵으로’를 누르세요.";
                default -> "‘연결 확인’을 누르세요.";
            };
            TextView text=a.label(stage+"/3  "+instruction,CAPTION_SP,TEAL,true);
            text.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
            a.flex(line,text);
            line.addView(a.button("안내 닫기",BG,TEAL,()->{
                guided=false;
                dismiss.run();
                render();
            }));
            body.addView(line);
        } else {
            body.addView(a.label("로그인 후 샵으로 → 연결 확인을 누르세요. SNS의 로그인 유지 옵션도 확인하세요.",CAPTION_SP,SUB,false));
            var autofill=a.getSystemService(android.view.autofill.AutofillManager.class);
            if (autofill!=null && !autofill.isEnabled())
                body.addView(a.label("자동완성을 쓰려면 기기 설정에서 비밀번호 관리자를 선택하세요.",CAPTION_SP,SUB,false));
        }
        a.gap(body,8);
        LinearLayout buttons=a.row();
        boolean returnFirst=guided && stage!=3;
        a.flex(buttons,a.button("샵으로",returnFirst?TEAL:PALE,returnFirst?WHITE:TEAL,()->{
            if (guided) {stage=3;render();}
            home.run();
        }));
        buttons.addView(new Space(a),a.dp(8),1);
        a.flex(buttons,a.button("연결 확인",returnFirst?PALE:TEAL,returnFirst?TEAL:WHITE,verify));
        body.addView(buttons);
    }
}
