package app.keyscope.rhythm;

public final class PatternLabelsTest {
    public static void main(String[] args){
        String[][] cases={
            {"Chordstream · Jumpstream","切换 · 双押切"},
            {"HB  ·  Shield","HB · 盾／反盾"},
            {"Mix · Gluts","Mix · 换轨叠"},
            {"RC · Brackets Tech","RC · 交错大押 · 技巧"},
            {"Density · DCS Density","长条密度 · 密切"},
            {"JS Density","双押切面"},
            {"Wildcard · Speedy WC","Wildcard · 乱型 WC"},
            {"LN · Release","LN · 放手"},{"Vibro","Vibro"},{"Unknown","Unknown"}
        };
        for(String[] pair:cases)assert pair[1].equals(PatternLabels.chinese(pair[0])):pair[0];
        System.out.println("PASS pattern labels, original fallback, compound categories and suffixes");
    }
}
