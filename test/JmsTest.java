package james;

import io.james.runtime.JmsProgram;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.swing.SwingUtilities;
import static io.james.runtime.JmsProgram.*;
import static james.Tools.*;

public final class JmsTest {
    static int tests;
    interface Attempt {void run()throws Exception;}
    static void yes(boolean ok,String msg){
        if(!ok)throw new AssertionError(msg);tests++;
    }
    static void rejects(Attempt operation,Class<? extends Exception> kind,String message)throws Exception{
        try{operation.run();}catch(Exception ex){yes(kind.isInstance(ex),message+" returned "+ex);return;}
        throw new AssertionError("Unexpected success: "+message);
    }
    static byte[] module(int arity,int... program)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes);
        out.writeInt(MAGIC);out.writeByte(0);out.writeByte(1);out.writeByte(1);out.writeByte('r');out.writeByte(arity);
        out.writeShort(program.length);for(int b:program)out.writeByte(b);
        out.write(sha().digest(bytes.toByteArray()));return bytes.toByteArray();
    }
    static void malformed(int... program)throws Exception{
        byte[] data=module(1,program);
        rejects(()->JmsProgram.read(data),IOException.class,"Ill-formed instructions "+Arrays.toString(program));
    }
    static void badSource(String code)throws Exception{
        rejects(()->RuleCompiler.compile(code),IOException.class,"Invalid rule source");
    }
    public static void main(String[] args)throws Exception{
        String example=resource("templates/Test.jrule");
        RuleCompiler.Result compiled=RuleCompiler.compile(example);
        JmsProgram p=compiled.program();byte[] encoded=compiled.module();
        yes(encoded.length==209&&p.exports().size()==4,"JMS v1 sample");
        yes(Arrays.equals(encoded,RuleCompiler.compile("// extra comment\n"+example.replace("level","tier")).module()),"No source metadata");
        yes(!new String(encoded,StandardCharsets.ISO_8859_1).contains("coins"),"No argument identifiers");
        yes(p.run("initial")==100&&p.run("reward",100,1)==150&&p.run("reward",100,5)==175,"Initial and reward");
        yes(p.run("purchase",15)==15&&p.run("purchase",30)==0&&p.run("purchase",65)==35,"Purchase rule");
        yes(p.run("reward",999998,5)==999999,"Upper bound");
        yes(p.run("points",3,2)==7&&p.run("points",1,7)==0,"Score");
        rejects(()->p.run("absent"),IllegalArgumentException.class,"Unknown export");
        rejects(()->p.run("reward",1),IllegalArgumentException.class,"Arity mismatch");
        rejects(()->p.run("reward",Long.MAX_VALUE,1),ArithmeticException.class,"Overflow");
        JmsProgram calc=RuleCompiler.compile("""
            rule ops(x,y) = (x + 4) * y - (x / y) + (x % y);
            rule lazy(x) = x == 0 ? 7 : 100 / x;
            rule both(x) = x != 0 && 100 / x > 2;
            rule either(x) = x == 0 || 100 / x > 2;
            rule logical(x) = !x || x < 5 && x >= 2;
            rule nested(x) = x <= 0 ? x < 0 ? -2 : 0 : min(x, 2);
            rule divide(x,y) = x / y;
            rule neg(x) = -x;
            rule first() = -9223372036854775808;
            rule bounded(x) = clamp(x,10,1);
            """).program();
        yes(calc.run("lazy",0)==7&&calc.run("lazy",4)==25,"Conditional evaluation");
        yes(calc.run("both",0)==0&&calc.run("either",0)==1,"Logical short circuit");
        yes(calc.run("logical",0)==1&&calc.run("logical",5)==0&&calc.run("logical",3)==1,"Boolean precedence");
        yes(calc.run("nested",-1)==-2&&calc.run("nested",0)==0&&calc.run("nested",20)==2,"Nested decisions");
        yes(calc.run("first")==Long.MIN_VALUE,"Minimum long");
        rejects(()->calc.run("divide",Long.MIN_VALUE,-1),ArithmeticException.class,"Division overflow");
        rejects(()->calc.run("neg",Long.MIN_VALUE),ArithmeticException.class,"Negation overflow");
        rejects(()->calc.run("divide",9,0),ArithmeticException.class,"Division by zero");
        rejects(()->calc.run("bounded",5),IllegalArgumentException.class,"Invalid bounds");
        Random random=new Random(9907);
        for(int i=0;i<5000;i++){
            long x=random.nextInt(200000)-100000,y=random.nextInt(100)+1;
            if(calc.run("ops",x,y)!=(x+4)*y-x/y+x%y)throw new AssertionError("Math disagreement");
        }
        yes(true,"5,000 arithmetic cross-checks");
        for(String s:List.of("","// blank","rule bad(a,a) = 0;","rule f() = 1; rule f() = 2;","rule f(x) = y;",
                "rule bad(x)=open(x);","rule bad()=take(0);","rule f()=1","rule f()=99999999999999999999;","rule bad() = 's';",
                "rule x()="+"(".repeat(60)+"1"+")".repeat(60)+";","rule x()="+"1+".repeat(1000)+"1;"))badSource(s);
        malformed(126,RET);malformed(ARG,1,RET);malformed(ADD,RET);malformed(RET);
        malformed(ARG,0);malformed(ARG,0,ARG,0,RET);malformed(CONST,0,RET);
        malformed(ARG,0,JZ,0,0,ARG,0,RET);
        malformed(ARG,0,JZ,0,6,ARG,0,RET);
        malformed(ARG,0,JZ,80,100,ARG,0,RET);
        malformed(ARG,0,JZ,0,7,ARG,0,RET);
        malformed(ARG,0,RET,ARG,0,RET);
        int[] tooDeep=new int[131];for(int i=0;i<130;i+=2)tooDeep[i]=ARG;tooDeep[130]=RET;malformed(tooDeep);
        byte[] corrupt=encoded.clone();corrupt[38]^=1;
        rejects(()->JmsProgram.read(corrupt),IOException.class,"Payload checksum");
        rejects(()->JmsProgram.read(Arrays.copyOf(encoded,encoded.length-1)),IOException.class,"Truncated module");
        rejects(()->JmsProgram.read(new byte[MAX_BYTES+1]),IOException.class,"Oversize module");
        Path folder=Files.createTempDirectory("james-tmp-");
        try{
            Path source=dir(folder.resolve("rules"));Path staged=folder.resolve("generated");
            Files.write(source.resolve("Test.jms"),encoded);
            var module=RuleCompiler.stage(source,staged,new Runner(s->{}));
            yes(module.size()==1&&Arrays.equals(encoded,Files.readAllBytes(staged.resolve("james/rules/Test.jms"))),"Precompiled module staging");
            Files.writeString(source.resolve("Test.jrule"),example);
            rejects(()->RuleCompiler.stage(source,folder.resolve("out"),new Runner(s->{})),IOException.class,"Duplicate program");
            SwingUtilities.invokeAndWait(()->{
                Design.setup();RuleStudio lab=new RuleStudio();
                yes(lab.value.getText().equals("150"),"Editor example");
                lab.arguments.setText("100, 5");lab.runNow();yes(lab.value.getText().equals("175"),"Editor run");
                lab.editor.setText("rule r(x) = ;");lab.runNow();yes(!lab.run.isEnabled()&&!lab.export.isEnabled(),"Broken source blocked");
                try{lab.loadModule(source.resolve("Test.jms"),encoded);}catch(IOException ex){throw new AssertionError(ex);}
                yes(!lab.editor.isEditable()&&lab.value.getText().equals("150"),"Read-only binary module");
            });
        }finally{cleanup(folder,System.out::println);}
        System.out.println("PASS  "+tests+" JMS compiler, VM and editor checks, including 5,000 integer calculations.");
    }
}
