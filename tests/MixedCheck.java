package app.keyscope.rhythm;

import java.nio.file.*;
import java.io.*;

public class MixedCheck {
    public static void main(String[] args) throws Exception {
        for(String file:args) {
            Chart c=Chart.parse(Files.readAllBytes(Paths.get(file)));
            for(double rate:new double[]{.5,1,1.37,2}) System.out.println(new Mixed.Rows(c).interlude(rate));
        }
        BufferedReader reader=new BufferedReader(new InputStreamReader(System.in));
        for(String s;(s=reader.readLine())!=null;) {
            String[] parts=s.split(" ");float[] x=new float[10];
            for(int k=0;k<10;k++) x[k]=Float.parseFloat(parts[k]);
            System.out.println(Mixed.predict(x)+" "+Mixed.correction(433,x,12.5));
        }
    }
}
