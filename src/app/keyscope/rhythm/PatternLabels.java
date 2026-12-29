package app.keyscope.rhythm;

/** Display only. The original pattern report stays unchanged in the analysis cache. */
final class PatternLabels {
    private PatternLabels(){}
    static String chinese(String raw){
        StringBuilder out=new StringBuilder();
        String parent="";
        for(String part:raw.split("·")){
            String key=part.trim();
            if(out.length()!=0)out.append(" · ");
            if(parent.equals("Density")&&key.endsWith(" Density")){
                String name=term(key);
                out.append(name.endsWith("面")?name.substring(0,name.length()-1):name);
            }else out.append(term(key));
            parent=key;
        }
        return out.toString();
    }
    private static String term(String name){
        if(name.endsWith(" Tech"))return term(name.substring(0,name.length()-5))+" · 技巧";
        if(name.endsWith(" Hybrid"))return term(name.substring(0,name.length()-7))+" · 米面混合";
        switch(name){
            case "Stream":return "乱键";
            case "Rolls":return "滚动";
            case "Trills":return "交互";
            case "Minitrills":return "短交互";
            case "Chordstream":return "切换";
            case "Jumpstream":return "双押切";
            case "Handstream":return "三押切";
            case "Jumptrill":return "对拍";
            case "Split Trill":return "对切";
            case "Double Stream":return "双乱";
            case "Dense Chordstream":return "密切";
            case "Light Chordstream":return "轻切";
            case "Brackets":return "交错大押";
            case "Chord Rolls":return "多押滚动";
            case "Jacks":return "叠键";
            case "Longjacks":return "纵连";
            case "Minijacks":return "短纵";
            case "Chordjacks":return "多押叠";
            case "Quadstream":return "四押切";
            case "Gluts":return "换轨叠";
            case "Coordination":return "协调";
            case "Column Lock":return "锁指";
            case "Release":return "放手";
            case "Shield":return "盾／反盾";
            case "Density":return "长条密度";
            case "JS Density":return "双押切面";
            case "HS Density":return "三押切面";
            case "DS Density":return "双乱面";
            case "DCS Density":return "密切面";
            case "LCS Density":return "轻切面";
            case "Inverse":return "反键";
            case "Jacky WC":return "叠型 WC";
            case "Speedy WC":return "乱型 WC";
            case "Jumpstream/Handstream":return "双押切／三押切";
            case "Tech":return "技巧";
            case "Hybrid":return "米面混合";
            case "Uncategorised":return "未分类";
            case "Vibro":return "Vibro";
            case "SV":return "变速";
            default:return name;
        }
    }
}
