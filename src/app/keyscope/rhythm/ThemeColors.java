package app.keyscope.rhythm;

/** Stable identifiers are shared by the launcher and the in-game display. */
final class ThemeColors {
    static final String KEY="themeColor", MODE="displayMode", DARK="dark", LIGHT="light", AUTO="auto";
    static final String GAME_MODE="overlayMode",CARD_CLEAR="cardTransparency",HUD_CLEAR="hudTransparency";
    static final int MAX_CLEAR=40,DEFAULT_CARD=2,DEFAULT_HUD=6;
    private static final int MINT=2;
    static final ThemeColors[] ALL={
        new ThemeColors("iris","鸢尾紫",0xffbcaaff,0xff352e50,0xff625589,false),
        new ThemeColors("sky","晴空蓝",0xff8ccaff,0xff1e3954,0xff38648c,false),
        new ThemeColors("mint","薄荷绿",0xff79e4cb,0xff193e3d,0xff306d65,false),
        new ThemeColors("rose","樱花粉",0xffffabc9,0xff4b2b40,0xff894764,false),
        new ThemeColors("apricot","杏橙",0xffffb988,0xff483326,0xff86583b,false),
        new ThemeColors("ice","月光银",0xffdce4f4,0xff323b4c,0xff5a6680,false)
    };
    static final ThemeColors[] DAY={
        day(0,0xff6043b9,0xffeee9ff,0xffc0b1ef),
        day(1,0xff145e9c,0xffe1f1ff,0xff99c7ec),
        day(2,0xff006856,0xffdcf6ee,0xff8ed5c5),
        day(3,0xffa52b62,0xffffe6f0,0xffeaa3c0),
        day(4,0xff93440b,0xffffecda,0xfff0b985),
        day(5,0xff46546b,0xffe5ebf4,0xffb0bfd3)
    };
    // The light game surfaces are darker than App surfaces so that they stay subdued over a chart.
    private static final ThemeColors[] FOG={
        fog(0,0xff45278d),fog(1,0xff003e6c),fog(2,0xff004437),
        fog(3,0xff74113b),fog(4,0xff6c2d04),fog(5,0xff30405a)
    };
    private static ThemeColors fog(int i,int accent){
        ThemeColors d=DAY[i];
        return new ThemeColors(d.id,d.name,accent,0xffdbe4ee,0xffb0bbc7,true,true);
    }
    static ThemeColors day(int i,int accent,int active,int track){
        return new ThemeColors(ALL[i].id,ALL[i].name,accent,active,track,true);
    }
    final String id,name;
    final boolean light,soft;
    final int accent,active,track,peak,canvas,surface,edge,inset,control,ink,secondary,gold,card,hud,bar,warning;
    private static int tint(int base,int color,int amount){
        int rgb=0xff000000;
        for(int shift=0;shift<24;shift+=8){
            int value=(((base>>>shift)&255)*(100-amount)+((color>>>shift)&255)*amount+50)/100;
            rgb|=value<<shift;
        }
        return rgb;
    }
    private ThemeColors(String id,String name,int accent,int active,int track,boolean light){
        this(id,name,accent,active,track,light,false);
    }
    private ThemeColors(String id,String name,int accent,int active,int track,boolean light,boolean soft){
        this.soft=soft;
        this.id=id;this.name=name;this.accent=accent;this.active=active;this.track=track;this.light=light;
        boolean warm="apricot".equals(id)||"rose".equals(id);
        peak=soft?(warm?0xff0052a0:0xffa31d30):warm?(light?0xff0068b4:0xff56dafa):(light?0xffb72d3d:0xffff866f);
        canvas=soft?0xffd9dfe5:light?tint(0xfffbfbfc,accent,3):0xff10121c;
        surface=soft?tint(0xfff1f3f4,accent,3):light?0xffffffff:0xff1a1d2b;
        edge=soft?tint(0xffdce1e5,accent,9):light?tint(0xffebedf2,accent,5):0xff303446;
        inset=soft?0xfff9fafa:light?tint(0xfffdfdfe,accent,3):0xff121420;
        control=soft?tint(0xffe8eaec,accent,6):light?tint(0xfffafbfc,accent,5):0xff292c40;
        ink=soft?0xff141d2b:light?0xff1c2436:0xfff2f6fb;
        secondary=soft?0xff2d3b4b:light?0xff535f74:0xffaabbd0;
        gold=soft?0xff663900:light?0xff854f00:0xffffd08a;
        card=soft?surface:light?0xfcffffff:0xf9131d2a;
        hud=soft?tint(0xffebedef,accent,4):light?0xfafaffff:0xef101a27;
        bar=soft?tint(0xffd6dce0,accent,8):light?tint(0xffe4e9ed,accent,5):0xff39495c;
        warning=light?0xffaf213c:0xffffadb7;
    }
    static ThemeColors overlay(String id,String mode,boolean appLight){
        if(!useLight(mode,!appLight))return from(id);
        for(ThemeColors t:FOG)if(t.id.equals(id))return t;
        return FOG[MINT];
    }
    static int transparency(int percent){return Math.max(0,Math.min(MAX_CLEAR,percent));}
    int halo(int percent){
        int strength=Math.max(0,transparency(percent)-15)*9;
        return (strength<<24)|(light?0xffffff:0);
    }
    int background(boolean live,int percent){
        int alpha=Math.round(255*(100-transparency(percent))/100f);
        return ((live?hud:card)&0x00ffffff)|(alpha<<24);
    }
    int pattern(int index){
        switch(index%4){
            case 0:return gold;
            case 1:return accent;
            case 2:return soft?0xff624493:0xffb8abfc;
            default:return soft?0xff194d83:0xff84b7ed;
        }
    }
    int remap(int color,ThemeColors from){
        if(color==from.accent)return accent;
        if(color==from.ink)return ink;
        if(color==from.secondary)return secondary;
        if(color==from.gold)return gold;
        if(color==from.control)return control;
        if(color==from.inset)return inset;
        if(color==from.edge)return edge;
        if(color==from.surface)return surface;
        if(color==from.pattern(2))return pattern(2);
        if(color==from.pattern(3))return pattern(3);
        return color;
    }
    static boolean useLight(String mode,boolean systemDark){
        return LIGHT.equals(mode)||(AUTO.equals(mode)&&!systemDark);
    }
    static ThemeColors from(String id,boolean light){
        ThemeColors[] choices=light?DAY:ALL;
        for(ThemeColors palette:choices)if(palette.id.equals(id))return palette;
        return choices[MINT];
    }
    static boolean sidebar(int width,int height){
        return width>=930&&height>=480 || width>=720&&height>=600;
    }
    static int[] navigation(boolean sidebar){
        return sidebar?new int[]{0,3,1,4,5,2}:new int[]{0,3,1,4,2};
    }
    static int columns(int available,float scale){
        int min=(int)(96+68*Math.max(1f,scale));
        return available>=3*min+84?3:available>=2*(min-32)+60?2:1;
    }
    static ThemeColors from(String id){
        return from(id,false);
    }
}
