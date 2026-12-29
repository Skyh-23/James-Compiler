package james;

import java.nio.file.*;
import java.security.KeyStore;
import java.util.*;
import static james.Tools.*;

/** Import a disposable EC key and verify that an Android update still has the original certificate. */
public class ImportTest {
    public static void main(String[] args) throws Exception {
        Path work=Files.createTempDirectory("james-tmp-").toRealPath();
        char[] oldPassword=Identity.generatePassword(),newPassword=Identity.generatePassword();
        Runner runner=new Runner(s->{});
        try {
            Path original=work.resolve("original.p12");
            runner.exec(work,Map.of("JAMES_TEST_PASS",new String(oldPassword)),null,false,List.of(
                    javaTool("keytool"),"-genkeypair","-keyalg","EC","-groupname","secp256r1","-validity","3650",
                    "-alias","app","-storetype","PKCS12","-keystore",original,"-dname","CN=Disposable update test",
                    "-storepass:env","JAMES_TEST_PASS","-noprompt"));
            String before=digest(original);
            KeyStore store=KeyStore.getInstance(original.toFile(),oldPassword);
            String certificateHash=HEX.formatHex(sha().digest(store.getCertificate("app").getEncoded()));
            Identity identity=Identity.importKey(original,"app",oldPassword,work.resolve("new.p12"),newPassword,runner);
            check(before.equals(digest(original)),"Import modified the source store");
            check(certificateHash.equals(identity.certificateHash()),"Import changed the certificate");
            Path root=work.resolve("Update");
            Blueprints.create(root,"java");
            Engine.Request request=new Engine.Request(root,identity.file(),identity.hash(),"",sdkPath(null),
                    work.resolve("release"),"sdk",false,true,null,true);
            Engine.Result result=new Engine(request,runner).build(newPassword);
            check(certificateHash.equals(result.details().certificate()),"Signed APK certificate differs from the original");
            System.out.println("PASS  Imported EC key produced a dual-signed APK with the original certificate. Original file unchanged.");
        } finally {
            Arrays.fill(oldPassword,'\0');Arrays.fill(newPassword,'\0');cleanup(work,System.out::println);
        }
    }
}
