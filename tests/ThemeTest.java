package app.keyscope.rhythm;

import java.util.Arrays;
import java.util.HashSet;

public class ThemeTest {
    private static double channel(int color){
        double v=(color&255)/255.;
        return v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4);
    }
    private static double brightness(int color){
        return .2126*channel(color>>16)+.7152*channel(color>>8)+.0722*channel(color)+.05;
    }
    public static void main(String[] args){
        HashSet<String> ids=new HashSet<>();
        assert ThemeColors.from(null)==ThemeColors.from("future");
        assert ThemeColors.from(null).id.equals("mint");
        assert !ThemeColors.useLight(null,false);
        assert !ThemeColors.overlay(null,null,true).light;
        assert ThemeColors.transparency(-1)==0 && ThemeColors.transparency(100)==40;
        for(ThemeColors color:ThemeColors.ALL){
            assert ids.add(color.id)&&ThemeColors.from(color.id)==color;
            for(int bg:new int[]{color.active,0xff121420,0xff1a1d2b,0xff131d2a}){
                assert brightness(color.accent)/brightness(bg)>=4.5:color.name;
            }
        }
        for(boolean dark:new boolean[]{true,false}){
            assert ThemeColors.useLight("auto",dark)!=dark;
            assert !ThemeColors.useLight("dark",dark);
            assert ThemeColors.useLight("light",dark);
            for(ThemeColors base:ThemeColors.ALL){
                ThemeColors t=ThemeColors.from(base.id,!dark);
                assert t.light!=dark&&t.id.equals(base.id);
                for(int bg:new int[]{t.inset,t.active,t.surface,t.canvas,t.card,t.hud}){
                    for(int fg:new int[]{t.ink,t.secondary,t.accent,t.gold}){
                        double ratio=brightness(fg)/brightness(bg);
                        assert Math.max(ratio,1/ratio)>=4.5:t.name+" "+Integer.toHexString(fg)+" on "+Integer.toHexString(bg);
                    }
                }
                assert t.peak!=t.accent&&t.peak!=t.gold;
                ThemeColors g=ThemeColors.overlay(t.id,"auto",t.light);
                assert g.soft==t.light&&g.id.equals(base.id);
                assert ThemeColors.overlay(t.id,"dark",t.light)==base;
                ThemeColors soft=ThemeColors.overlay(t.id,"light",t.light);
                assert soft.soft && soft!=ThemeColors.from(t.id,true);
                assert soft.remap(base.accent,base)==soft.accent;
                assert soft.remap(base.ink,base)==soft.ink;
                for(boolean live:new boolean[]{true,false}){
                    assert (g.background(live,0)>>>24)==255;
                    assert (g.background(live,15)>>>24)==217;
                    assert (g.background(live,40)>>>24)==153;
                    assert (g.halo(15)>>>24)==0 && (g.halo(40)>>>24)>200;
                    int bg=g.background(live,15);
                    int blend=0;
                    for(int shift:new int[]{16,8,0})blend|=Math.round(((bg>>>shift)&255)*.85f+(g.light?0:255*.15f))<<shift;
                    for(int ink:new int[]{g.ink,g.accent,g.gold,g.secondary}){
                        double ratio=brightness(ink)/brightness(blend);
                        assert Math.max(ratio,1/ratio)>=4.5:g.name+" "+Integer.toHexString(ink)+" on "+Integer.toHexString(blend)+" "+Math.max(ratio,1/ratio);
                    }
                }
                if("apricot".equals(t.id))assert (base.peak&255)>200;
            }
        }
        for(int w:new int[]{320,360,393,411,480,600,680}){
            assert !ThemeColors.sidebar(w,900);
            assert Arrays.equals(ThemeColors.navigation(false),new int[]{0,3,1,4,2});
            for(float scale:new float[]{1f,1.3f,1.6f,2f}){
                int n=ThemeColors.columns(w,scale);
                assert ThemeColors.ALL.length%n==0;
                assert (w-52-(n-1)*8)/n>=48+44*scale;
            }
        }
        assert ThemeColors.sidebar(813,1219)&&ThemeColors.sidebar(1219,813);
        assert !ThemeColors.sidebar(935,410);
        assert Arrays.equals(ThemeColors.navigation(true),new int[]{0,3,1,4,5,2});
        System.out.println("PASS theme id fallback, accent contrast, phone/tablet nav and tile sizes");
    }
}
