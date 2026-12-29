package james;
import io.james.runtime.PqVerifier;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import static james.Tools.*;
public class PqTest {
    public static void main(String[] args)throws Exception {
        int passed=0,positive=0;
        for(String line:Files.readAllLines(Path.of(args[0]))){
            String[] p=line.split("\\|",-1);
            boolean actual=PqVerifier.verify(HEX.parseHex(p[1]),HEX.parseHex(p[2]),HEX.parseHex(p[3]),HEX.parseHex(p[4]));
            if(actual!=Boolean.parseBoolean(p[5]))throw new AssertionError("ACVP "+p[0]);
            if(actual)positive++;
            passed++;
        }
        if(passed==0||positive==0||positive==passed)throw new AssertionError("Missing test cases.");
        System.out.println("NIST ACVP ML-DSA-65 pure external: "+passed+" passed ("+positive+" valid, "+(passed-positive)+" invalid).");
        if(args.length>1){
            KeyStore ks=KeyStore.getInstance("PKCS12");ks.load(null,null);
            char[] pass=Identity.generatePassword();
            PostQuantum.enroll(ks,pass);
            byte[] pub=PostQuantum.publicKey(ks,pass);
            byte[] message=random(20000);
            byte[] sig=PostQuantum.sign(ks,pass,message);
            if(!PqVerifier.verify(pub,message,PqVerifier.context(),sig))throw new AssertionError("Round trip failed.");
            message[0]^=1;
            if(PqVerifier.verify(pub,message,PqVerifier.context(),sig))throw new AssertionError("Modified message accepted.");
            System.out.println("ML-DSA-65 round trip and negative check passed.");
        }
    }
}
