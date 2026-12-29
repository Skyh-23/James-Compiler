package james;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import io.james.runtime.PqVerifier;
import static james.Tools.*;

record Identity(Path file,String alias,String hash, X509Certificate certificate,byte[] pqPublic) {
    static {
        System.setProperty("keystore.pkcs12.keyPbeIterationCount","600000");
        System.setProperty("keystore.pkcs12.certPbeIterationCount","600000");
        System.setProperty("keystore.pkcs12.macIterationCount","600000");
    }
    String certificateHash() throws Exception { return HEX.formatHex(sha().digest(certificate.getEncoded())); }
    static char[] generatePassword() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random(24)).toCharArray();
    }
    static Identity importKey(Path source,String alias,char[] oldPass,Path target,char[] password,Runner runner)throws Exception{
        check(!Files.exists(target,LinkOption.NOFOLLOW_LINKS),"Choose an unused output path for the new James profile.");
        check(password.length>=16,"Use a new password of at least 16 printable characters.");
        for(char c:password)check(c>=33&&c<=126,"Use printable ASCII characters without spaces for the new password.");
        KeyStore old=KeyStore.getInstance(need(source,"Select an existing PKCS#12 or JKS.").toFile(),oldPass);
        check(old.entryInstanceOf(alias,KeyStore.PrivateKeyEntry.class),"Private key alias not found.");
        check(!old.containsAlias("james-ml-dsa-65-seed"),"This is already a James profile. Back it up and use it directly.");
        PrivateKey oldKey=(PrivateKey)old.getKey(alias,oldPass);
        X509Certificate cert=(X509Certificate)old.getCertificate(alias);
        cert.checkValidity();scheme(cert.getPublicKey());
        KeyStore profile=KeyStore.getInstance("PKCS12");profile.load(null,null);
        profile.setKeyEntry("james",oldKey,password,old.getCertificateChain(alias));
        PostQuantum.enroll(profile,password);
        Path tmp=Files.createTempDirectory(dir(target.getParent()),"james-tmp-");
        try{
            Path partial=tmp.resolve("converted.p12");
            try(var stream=Files.newOutputStream(partial)){profile.store(stream,password);}
            Identity created=unlock(partial,password,"james","");
            check(created.certificate.equals(cert),"Certificate mismatch during import.");
            Files.move(partial,target);
            return new Identity(target,"james",created.hash,cert,created.pqPublic);
        }finally{cleanup(tmp,runner.log);}
    }
    static Identity create(Path file,char[] password,Runner runner) throws Exception {
        check(password.length>=16,"Use at least 16 characters or generate a password.");
        for(char c:password)check(c>=33 && c<=126,"Use printable ASCII characters without spaces for a new PKCS#12 password.");
        check(!Files.exists(file,LinkOption.NOFOLLOW_LINKS),"A key already exists at "+file+". Choose a new path or use the existing key.");
        dir(file.getParent());
        Path tmp=Files.createTempDirectory(file.getParent(),"james-tmp-");
        try{
            Path pk=tmp.resolve("identity.p12");
            String token="JAMES_EPHEMERAL_"+HEX.formatHex(random(8));
            // Only keytool sees this environment variable. No password is passed as a command-line argument.
            runner.exec(tmp,Map.of(token,new String(password)),null,false,List.of(javaTool("keytool"),
                "-J-Dkeystore.pkcs12.keyPbeIterationCount=600000","-J-Dkeystore.pkcs12.certPbeIterationCount=600000",
                "-J-Dkeystore.pkcs12.macIterationCount=600000","-genkeypair","-keystore",pk,"-storetype","PKCS12",
                "-storepass:env",token,"-alias","james","-dname","CN=James Android Release","-keyalg","RSA",
                "-keysize","3072","-sigalg","SHA256withRSA","-validity","10950","-noprompt"));
            KeyStore store=KeyStore.getInstance(pk.toFile(),password);
            PostQuantum.enroll(store,password);
            try(OutputStream stream=Files.newOutputStream(pk)){store.store(stream,password);}
            Identity created=unlock(pk,password,"james","");
            Files.move(pk,file);
            return new Identity(file,created.alias,created.hash,created.certificate,created.pqPublic);
        }finally{cleanup(tmp,runner.log);}
    }
    static Identity unlock(Path key,char[] password,String alias,String expected)throws Exception{
        need(key,"Select a signing key first.");
        check(password.length>0,"Enter the signing password.");
        KeyStore store;
        try{store=KeyStore.getInstance(key.toFile(),password);}
        catch(GeneralSecurityException|IOException e){throw error("Cannot unlock signing key. Check the password and PKCS#12 or JKS file.");}
        if(alias.isBlank()){
            List<String> found=new ArrayList<>();
            for(String s:Collections.list(store.aliases()))if(store.entryInstanceOf(s,KeyStore.PrivateKeyEntry.class))found.add(s);
            check(found.size()==1,"Choose one signing alias with --alias or keyAlias in james.properties.");
            alias=found.get(0);
        }
        check(store.entryInstanceOf(alias,KeyStore.PrivateKeyEntry.class),"Signing key alias not found: "+alias);
        X509Certificate cert=(X509Certificate)store.getCertificate(alias);
        cert.checkValidity();
        try {check(store.getKey(alias,password) instanceof PrivateKey,"No private signing key for "+alias);}
        catch(UnrecoverableKeyException e){throw error("James requires the same password for the keystore and private key.");}
        byte[] pq=PostQuantum.publicKey(store,password);
        String hash=PqVerifier.accessHash(cert.getEncoded(),pq);
        if(!expected.isBlank())check(hash.equals(fingerprint(expected)),"Access hash mismatch. This is not the signing key pinned to the project.");
        return new Identity(key,alias,hash,cert,pq);
    }
    byte[] sign(byte[] content,char[] password)throws Exception {
        KeyStore store=KeyStore.getInstance(file.toFile(),password);
        PrivateKey privateKey=(PrivateKey)store.getKey(alias,password);
        Signature signer=Signature.getInstance(scheme(certificate.getPublicKey()));
        signer.initSign(privateKey);
        signer.update(content);
        return signer.sign();
    }
    static String scheme(PublicKey key)throws IOException{
        return switch(key.getAlgorithm()){case "RSA"->"SHA256withRSA";case "EC"->"SHA256withECDSA";default->throw error("Use an RSA or EC Android signing key.");};
    }
}
