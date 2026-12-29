package app.keyscope.rhythm;

public class HudOptionsTest {
    public static void main(String[] args) {
        assert !Options.DEFAULT_CHART_PAGE;
        assert (Options.DEFAULTS&Options.LANE_DISPLAY)==0;
        for(int mask=0;mask<8;mask++){
            int rows=Options.resultRows((mask&1)!=0,(mask&2)!=0,(mask&4)!=0);
            assert rows==mask<<21;
        }
        for(int flags=0;flags<128;flags++){
            int f=Options.DEFAULTS|((flags&7)<<21)|((flags>>>3)<<26);
            for(int middle=0;middle<3;middle++){
                Options o=new Options(null,f).withMiddle(middle).withThreads(3);
                Options watching=o.withHud(~o.flags);
                assert (watching.flags^o.flags)==Options.HUD_CONTENT;
                assert watching.hud(true)==o.hud(true)&&watching.hud(false)==o.hud(false);
                assert watching.withHud(o.flags).flags==o.flags&&watching.threads()==3;
                for(int m=0;m<3;m++){
                    Options translated=o.withTranslation(m);
                    assert translated.translation()==m;
                    assert translated.withTranslation(0).flags==o.flags;
                    assert translated.withThreads(4).withMiddle(1).translation()==m;
                }
                assert o.middle()==middle&&o.threads()==3;
                assert o.liveFlags()==0;
                assert o.has(Options.LANE_DISPLAY)==((flags&7)!=0);
                assert o.hudBase()==85-24*Integer.bitCount((flags>>3)&3);
                assert o.difficultyVisible()==(o.hudBase()>37);
                assert o.rules(0).isEmpty();
                assert o.rules(24).contains("Pro C")==!o.has(Options.HIDE_JUDGE);
                assert o.rules(24).contains("Const")==!o.has(Options.HIDE_CONST);
                assert !o.rules(8).contains("Const");
                assert !o.rules(16).contains("Pro");
                assert !o.rules(16).startsWith(" ");
            }
        }
        System.out.println("PASS 128 display combinations x 3 middle modes, Const and grade visibility");
    }
}
