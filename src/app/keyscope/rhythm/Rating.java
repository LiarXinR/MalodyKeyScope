package app.keyscope.rhythm;

final class Rating {
    // Stable model IDs are persisted by 0.1.6. Picker order is independent.
    static final String[] MODELS={"Sunny","Mixed","Azusa","Roxy","Daniel","Companella","XDC1","Polaris","Proj7k"};
    static final int[] PICKER={1,0,2,3,4,5,6,7,8};
    static final String[] GUIDE={
        "想看变速对星数的影响，可以选 Sunny。4K、6K、7K 还能分别查看单点和长条段位。",
        "日常推荐。根据键数、长条比例和难度自动选择算法，部分 4K 谱会综合多个结果。",
        "适合长条不超过 18% 的 4K 单点谱。可参考 Reform 段位，也会考虑长谱对耐力的要求。",
        "适合长条不超过 18% 的 4K 单点谱。想核对 Alpha 到 Zeta 的段位时可以选它。",
        "适合 Alpha 及以上的 4K 高难单点谱。单独计算星数，长条只看按下的时机。",
        "适合中低难度的 4K 谱。综合叠键、切换和体力要求，可以和 Mixed 对照。",
        "适合中高难度的 4K 谱。考虑双手负担、耐力和长条。低于 Alpha 时不细分段位。",
        "适合 7K 单点谱和长条谱。根据倍速和长条比例调整段位，方便比较不同倍速。",
        "适合 7K 技巧谱。模拟手指配合和双手负担，单独计算星数和 Regular 段位。"
    };
    final double star;
    final String rank,model,patterns;
    String starSource(){
        return "Daniel".equals(model) || "Proj7k".equals(model)?model:"Sunny";
    }
    double numeric=Double.NaN;
    double lnStar;
    String composition="";
    boolean vibro,sv;
    float[] curve;
    Rating(double star,String rank,String model) {
        this(star,rank,model,"");
    }
    Rating(double star,String rank,String model,String patterns) {
        this.star=star;this.rank=rank;this.model=model;this.patterns=patterns;
    }
    static Rating compute(Chart c,double rate,int model) {
        String label=MODELS[model];
        if(model>1 && c.keys!=4) return new Rating(Double.NaN,"仅支持 4K",label);
        if(model==4) return daniel(c,rate,label);
        if(model==3) return roxy(c,rate,label);
        if(model==2) return azusa(c,rate,label);
        double sunny=c.rework(rate),ln=c.holds/(double)c.notes;
        if(model==1 && c.keys==4 && Double.isFinite(sunny)) {
            boolean marathon=c.heads[c.heads.length-1]>300000;
            if(ln<=.15) {
                Mixed correction=marathon?c.mixed(rate):null;
                Roxy ro=correction==null?c.roxy(rate):Roxy.evaluate(c,rate,correction);
                double az=c.azusa(rate);
                if(correction!=null) az=correction.adjust(az);
                if(ro.inScope() && !ro.preferAzusa(Mixed.fixed(az)))
                    return new Rating(3.4+.38*ro.value,Azusa.rank(ro.value),"Mixed · Roxy");
                if(Double.isFinite(az)) {
                    if(!ro.inScope() && sunny<9 && Mixed.fixed(az)<11) {
                        Mixed m=c.mixed(rate);
                        if(Double.isFinite(m.comp)) return new Rating(3.4+.38*az,m.rc(az,false),"Mixed · 融合");
                    }
                    return new Rating(3.4+.38*az,Azusa.rank(az),"Mixed · Azusa");
                }
                Rating dn=daniel(c,rate,"Mixed · Daniel");
                if(Double.isFinite(dn.star) && !dn.rank.startsWith("<")) return dn;
            } else {
                if(sunny<9) {
                    Mixed m=c.mixed(rate);
                    double az=c.azusa(rate);
                    if(Double.isFinite(m.comp))
                        return new Rating(sunny,m.rc(az,true)+" / "+SunnyRanks.ln4(sunny),
                                Mixed.fixed(az)<11?"Mixed · 融合":"Mixed · Companella");
                }
                Rating rc=sunny<9?azusa(c,rate,"Azusa"):daniel(c,rate,"Daniel");
                if(Double.isFinite(rc.star) && !(sunny>=9 && rc.rank.startsWith("<")))
                    return new Rating(sunny,rc.rank+" / "+SunnyRanks.ln4(sunny),"Mixed · "+rc.model);
            }
        }
        return new Rating(sunny,SunnyRanks.rank(c.keys,ln,sunny),model==1?"Mixed · Sunny":label);
    }
    private static Rating daniel(Chart c,double rate,String label) {
        double star=c.daniel(rate);
        return new Rating(star,Double.isFinite(star)?Azusa.danRank(star):"",label);
    }
    private static Rating azusa(Chart c,double rate,String label) {
        if(c.notes<80 || c.holds>c.notes*.18) return new Rating(Double.NaN,"至少 80 音符，LN ≤ 18%",label);
        double value=c.azusa(rate);
        return new Rating(3.4+.38*value,Azusa.rank(value),label);
    }
    private static Rating roxy(Chart c,double rate,String label) {
        Roxy ro=c.roxy(rate);
        if(!Double.isFinite(ro.value)) return new Rating(Double.NaN,"需 80 个单点，LN ≤ 18%",label);
        String rank=ro.inScope()?Azusa.rank(ro.value):ro.value<11?"< Alpha Low":"> Emik Zeta high";
        return new Rating(3.4+.38*ro.value,rank,label);
    }
}
