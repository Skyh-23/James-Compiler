package io.james.runtime;

import java.io.*;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

/** Portable, strict parser for the dual-signed, length-delimited JCI1 index. */
public final class PackageIndex {
    public static final int MAGIC=0x4a434931, MAX=16*1024*1024, MAX_ITEMS=100000;
    public static final String ENTRY="assets/james/integrity.jci";
    private static final Pattern SIGNING=Pattern.compile("(?i)META-INF/(?:MANIFEST\\.MF|[^/]+\\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)");
    private final Map<String,byte[]> files=new LinkedHashMap<>();
    private final List<String> order=new ArrayList<>();
    public final String accessHash;
    public final String certificateHash;
    public final String quantumHash;

    private static void require(boolean ok,String message)throws IOException{
        if(!ok)throw new IOException(message);
    }
    private static byte[] read(DataInputStream in,int size,int limit)throws IOException{
        require(size>0 && size<=limit,"Invalid signed field length");
        byte[] bytes=new byte[size];in.readFully(bytes);return bytes;
    }
    public static boolean tracked(String name){return !ENTRY.equals(name) && !SIGNING.matcher(name).matches() && !name.endsWith("/");}
    public int size(){return order.size();}
    public boolean matches(String name,byte[] data){
        byte[] expected=files.get(name);
        if(expected==null)return false;
        try{return MessageDigest.isEqual(expected,MessageDigest.getInstance("SHA-256").digest(data));}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    public static PackageIndex load(ZipFile zip,String expectedAccess,String installedCertSha256)throws Exception{
        ZipEntry e=zip.getEntry(ENTRY);
        require(e!=null && e.getSize()>=1 && e.getSize()<=MAX+16384,"Missing or invalid James package index");
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(zip.getInputStream(e)))){
            byte[] payload=read(in,in.readInt(),MAX);
            byte[] traditional=read(in,in.readInt(),8192);
            byte[] pq=read(in,PqVerifier.SIGNATURE_SIZE,PqVerifier.SIGNATURE_SIZE);
            require(in.read()==-1,"Trailing index bytes");
            return new PackageIndex(payload,traditional,pq,expectedAccess,installedCertSha256);
        }
    }
    private PackageIndex(byte[] body,byte[] standardSignature,byte[] quantumSignature,String expectedAccess,String expectedCert)throws Exception{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(body));
        require(in.readInt()==MAGIC,"Unsupported James index version");
        byte[] der=read(in,in.readInt(),32768);
        byte[] quantumKey=read(in,PqVerifier.PUBLIC_SIZE,PqVerifier.PUBLIC_SIZE);
        accessHash=PqVerifier.accessHash(der,quantumKey);
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        certificateHash=PqVerifier.hex(sha.digest(der));
        quantumHash=PqVerifier.hex(sha.digest(quantumKey));
        require(accessHash.equals(expectedAccess),"Release access hash mismatch");
        require(certificateHash.equals(expectedCert),"Installed APK signer mismatch");
        X509Certificate cert=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
        String alg=cert.getPublicKey().getAlgorithm();
        require("RSA".equals(alg)||"EC".equals(alg),"Unsupported signing key");
        Signature signature=Signature.getInstance("RSA".equals(alg)?"SHA256withRSA":"SHA256withECDSA");
        signature.initVerify(cert.getPublicKey());signature.update(body);
        require(signature.verify(standardSignature),"Invalid Android-key signature on file list");
        require(PqVerifier.verify(quantumKey,body,PqVerifier.context(),quantumSignature),"Invalid ML-DSA-65 signature on file list");
        int count=in.readInt();
        require(count>0 && count<=MAX_ITEMS,"Unexpected number of package files");
        for(int i=0;i<count;i++){
            String name=in.readUTF();
            require(tracked(name) && !name.isEmpty() && !files.containsKey(name),"Invalid file list");
            files.put(name,read(in,32,32));order.add(name);
        }
        require(in.read()==-1 && files.containsKey("AndroidManifest.xml") && files.containsKey("classes.dex"),"Incomplete package index");
    }
    public void checkInventory(ZipFile zip)throws IOException{
        Set<String> seen=new HashSet<>();
        int checked=0;
        Enumeration<? extends ZipEntry> all=zip.entries();
        while(all.hasMoreElements()){
            String name=all.nextElement().getName();
            require(seen.add(name),"Duplicate APK entry");
            if(!tracked(name))continue;
            require(files.containsKey(name),"Unlisted APK entry");
            checked++;
        }
        require(seen.contains(ENTRY) && checked==files.size(),"Missing APK file");
    }
    /** Check one complete pass, or a rotating batch on subsequent foreground checks. */
    public int verify(ZipFile zip,int cursor,long budget)throws Exception{
        checkInventory(zip);
        byte[] buffer=new byte[65536];
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        long used=0;
        for(int i=0;i<order.size();i++){
            String name=order.get(cursor);
            ZipEntry e=zip.getEntry(name);
            require(e!=null,"Missing protected entry");
            try(InputStream stream=zip.getInputStream(e)){
                int n;
                while((n=stream.read(buffer))!=-1){sha.update(buffer,0,n);used+=n;}
            }
            require(MessageDigest.isEqual(files.get(name),sha.digest()),"Signed file digest mismatch for "+name);
            cursor=(cursor+1)%order.size();
            if(used>=budget)break;
        }
        return cursor;
    }
}
