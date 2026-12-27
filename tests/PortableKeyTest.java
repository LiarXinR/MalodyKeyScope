package app.keyscope.rhythm;
import java.util.Arrays;
import java.security.GeneralSecurityException;
import java.io.IOException;

public class PortableKeyTest {
    public static void main(String[] args)throws Exception{
        PortableKey key=PortableKey.create();
        char[] pass="temporary test only".toCharArray();
        byte[] bytes=key.save(pass);
        assert key.id.equals(PortableKey.load(bytes,pass).id);
        try {PortableKey.load(bytes,"wrong".toCharArray());throw new AssertionError();}
        catch (IOException|GeneralSecurityException expected){}
        try {key.save(new char[2]);throw new AssertionError();}
        catch (IOException expected){}
        Arrays.fill(pass,'\0');
        System.out.println("P12 roundtrip, wrong password and minimum length OK");
    }
}
