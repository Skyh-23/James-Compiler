package io.james.runtime;

import java.io.*;

/** Production entry point for signed, installed JMS game rules. No filesystem or URL loader. */
public final class JamesVM {
    private final JmsProgram program;
    private JamesVM(JmsProgram program){this.program=program;}
    public static JamesVM open(String module)throws IOException{
        JamesIntegrity.requireVerified();
        if(module==null||!module.matches("[A-Za-z_][A-Za-z_0-9]{0,47}"))throw new IllegalArgumentException("Invalid JMS module name.");
        String path="james/rules/"+module+".jms";
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[4096];
        try(InputStream in=JamesIntegrity.context().getAssets().open(path)){
            int size;
            while((size=in.read(buffer))!=-1){
                if(out.size()+size>JmsProgram.MAX_BYTES)throw new IOException("JMS module too large.");
                out.write(buffer,0,size);
            }
        }
        byte[] bytes=out.toByteArray();
        JamesIntegrity.requireModule("assets/"+path,bytes);
        return new JamesVM(JmsProgram.read(bytes));
    }
    public long run(String rule,long... inputs){
        JamesIntegrity.requireVerified();
        return program.run(rule,inputs);
    }
    public Balance protect(long start,long minimum,long maximum){
        JamesIntegrity.requireVerified();
        try{return new Balance(program,new SealedLong(JamesState.counterKey(),start,minimum,maximum));}
        catch(java.security.GeneralSecurityException|IOException e){throw new SecurityException("Android Keystore unavailable for JMS values.",e);}
    }
    /** A value is bound to this module. The first argument of every update is its current value. */
    public static final class Balance implements AutoCloseable {
        private final JmsProgram program;
        private final SealedLong value;
        private Balance(JmsProgram program,SealedLong value){this.program=program;this.value=value;}
        public long read(){JamesIntegrity.requireVerified();return value.read();}
        public long apply(String rule,long... args){
            JamesIntegrity.requireVerified();return value.apply(program,rule,args);
        }
        @Override public void close(){value.close();}
    }
}
