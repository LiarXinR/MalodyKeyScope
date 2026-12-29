package app.keyscope.rhythm;

public class HoldShapeTest {
    public static void main(String[] args){
        // Visible widths after trimming a transparent border from each scanline.
        int[] round={0,0,16,28,36,42,48,52,56,59,62,64,66,68,70,70,72,72,73,74,74,74,74,74,74,74,74,74,74,74,74,74,74,74,74,74,74,74,0};
        int[] point={4,8,12,16,20,24,30,34,36,36,36,36,36,36,36,36,36,36,36,36};
        int[] flat={0,0,36,36,36,36,36,36,36,36,36,36,0};
        int[] noise={2,6,23,8,32,32,32,32,32,32,32,32};
        assert HoldShape.split(round,2,round.length-1)==16;
        assert HoldShape.split(point,0,point.length)==8;
        assert HoldShape.split(flat,2,flat.length-1)==2;
        assert HoldShape.split(noise,0,noise.length)==0;
        assert HoldShape.split(new int[]{1,2},0,2)==0;
        System.out.println("PASS round, triangle, flat, irregular and tiny hold bodies");
    }
}
