package james;

import io.james.runtime.JmsProgram;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import static io.james.runtime.JmsProgram.*;
import static james.Tools.*;

/** A deliberately small expression language for prices, rewards and other bounded game decisions. */
final class RuleCompiler {
    static final int MAX_SOURCE=131072, MAX_MODULES=64;
    static final String PREFIX="james/rules/";
    private static final Pattern NAME=Pattern.compile("[A-Za-z_][A-Za-z_0-9]{0,47}");
    private static final Pattern TOKEN=Pattern.compile("\\s+|//[^\\r\\n]*|[A-Za-z_][A-Za-z_0-9]*|[0-9]+|<=|>=|==|!=|&&|\\|\\||[()+*/%,;?:!<>=-]");
    private static final List<String> BINARY=List.of("||","&&","==","!=","<","<=",">",">=","+","-","*","/","%");
    private static final int[] PRIORITY={1,2,3,3,4,4,4,4,5,5,6,6,6};
    private static final int[] OPS={0,0,EQ,NE,LT,LE,GT,GE,ADD,SUB,MUL,DIV,REM};
    record Definition(String name,List<String> parameters){}
    record Result(byte[] module,JmsProgram program,List<Definition> definitions){}
    record Bundle(String name,byte[] digest,int exports){}
    private final String source;
    private final Matcher lexer;
    private int offset,pos,level;
    private String token;
    private final List<Definition> definitions=new ArrayList<>();
    private final List<String> parameters=new ArrayList<>();
    private final ByteBuffer code=ByteBuffer.allocate(MAX_CODE);
    private RuleCompiler(String source)throws IOException{
        this.source=source.startsWith("\ufeff")?source.substring(1):source;
        lexer=TOKEN.matcher(this.source);next();
    }
    static Result compile(String source)throws IOException{
        check(source!=null&&source.length()<=MAX_SOURCE&&source.getBytes(StandardCharsets.UTF_8).length<=MAX_SOURCE,"Rule source exceeds 128 KiB.");
        RuleCompiler compiler=new RuleCompiler(source);
        try{return compiler.build();}
        catch(BufferOverflowException large){throw compiler.problem("A single rule exceeds 8 KiB of bytecode.");}
    }
    static String readSource(Path file)throws IOException{
        need(file,"Select a .jrule file.");
        check(Files.size(file)<=MAX_SOURCE,"Rule source exceeds 128 KiB.");
        return Files.readString(file,StandardCharsets.UTF_8);
    }
    static byte[] readModule(Path file)throws IOException{
        need(file,"Select a .jms file.");
        check(Files.size(file)<=MAX_BYTES,"JMS modules may not exceed 256 KiB.");
        return Files.readAllBytes(file);
    }
    private IOException problem(String description){
        int line=1,col=1;
        for(int i=0;i<pos;i++){if(source.charAt(i)=='\n'){line++;col=1;}else col++;}
        return error("Line "+line+", column "+col+" — "+description);
    }
    private void next()throws IOException{
        for(;;){
            pos=offset;
            if(pos==source.length()){token="";return;}
            lexer.region(pos,source.length());
            if(!lexer.lookingAt())throw problem("Unexpected character.");
            token=lexer.group();offset=lexer.end();
            if(!token.isBlank()&&!token.startsWith("//"))return;
        }
    }
    private boolean take(String t)throws IOException{
        if(!token.equals(t))return false;
        next();return true;
    }
    private void expect(String t)throws IOException{if(!take(t))throw problem("Expected '"+t+"'.");}
    private String name()throws IOException{
        if(!NAME.matcher(token).matches()||token.equals("rule"))throw problem("Expected an identifier of 1 to 48 ASCII characters.");
        String n=token;next();return n;
    }
    private void emit(int op){code.put((byte)op);}
    private int branch(int op){emit(op);int at=code.position();code.putShort((short)0);return at;}
    private void resolve(int at){code.putShort(at,(short)code.position());}
    private void literal(long n){emit(CONST);code.putLong(n);}
    private void enter()throws IOException{if(++level>48)throw problem("Maximum expression nesting is 48.");}
    private void expression(int minPriority)throws IOException{
        enter();primary();
        while(true){
            int index=BINARY.indexOf(token);
            if(index<0||PRIORITY[index]<minPriority)break;
            next();
            if(index==0||index==1){
                int alternate=branch(JZ);
                if(index==0)literal(1);else{expression(PRIORITY[index]+1);emit(BOOL);}
                int end=branch(JMP);resolve(alternate);
                if(index==0){expression(PRIORITY[index]+1);emit(BOOL);}else literal(0);
                resolve(end);
            }else{
                expression(PRIORITY[index]+1);emit(OPS[index]);
            }
        }
        if(minPriority==0&&take("?")){
            int alternate=branch(JZ);
            expression(0);expect(":");
            int end=branch(JMP);resolve(alternate);expression(0);resolve(end);
        }
        level--;
    }
    private void primary()throws IOException{
        if(take("(")){expression(0);expect(")");return;}
        if(take("-")){
            if(take("9223372036854775808")){literal(Long.MIN_VALUE);return;}
            expression(7);emit(NEG);return;
        }
        if(take("!")){expression(7);emit(NOT);return;}
        if(!token.isEmpty()&&Character.isDigit(token.charAt(0))){
            try{literal(Long.parseLong(token));}catch(NumberFormatException ex){throw problem("Literal exceeds a signed 64-bit integer.");}
            next();return;
        }
        String n=name();
        if(take("(")){
            if(!Set.of("clamp","min","max").contains(n))throw problem("Unknown function '"+n+"'. Use min, max or clamp.");
            expression(0);expect(",");expression(0);
            if(n.equals("clamp")){expect(",");expression(0);}
            expect(")");emit(n.equals("clamp")?CLAMP:n.equals("min")?MIN:MAX);return;
        }
        int i=parameters.indexOf(n);
        if(i<0)throw problem("Unknown argument '"+n+"'.");
        emit(ARG);emit(i);
    }
    private Result build()throws IOException{
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(body);
        out.writeInt(MAGIC);out.writeByte(0);out.writeByte(0);
        Set<String> seen=new HashSet<>();
        while(!token.isEmpty()){
            if(definitions.size()>=MAX_RULES)throw problem("At most 64 rules per module.");
            expect("rule");String id=name();
            if(!seen.add(id))throw problem("Duplicate rule '"+id+"'.");
            expect("(");parameters.clear();
            if(!take(")")){
                do{
                    String n=name();
                    if(parameters.contains(n))throw problem("Duplicate argument '"+n+"'.");
                    if(parameters.size()>=MAX_ARGS)throw problem("At most 16 arguments per rule.");
                    parameters.add(n);
                }while(take(","));
                expect(")");
            }
            expect("=");code.clear();expression(0);expect(";");emit(RET);
            definitions.add(new Definition(id,List.copyOf(parameters)));
            out.writeByte(id.length());out.writeBytes(id);out.writeByte(parameters.size());
            out.writeShort(code.position());out.write(code.array(),0,code.position());
            if(body.size()+32>MAX_BYTES)throw problem("Module exceeds 256 KiB.");
        }
        if(definitions.isEmpty())throw problem("Write at least one rule.");
        byte[] data=body.toByteArray();data[5]=(byte)definitions.size();
        byte[] module=ByteBuffer.allocate(data.length+32).put(data).put(sha().digest(data)).array();
        return new Result(module,JmsProgram.read(module),List.copyOf(definitions));
    }
    static Map<String,Bundle> stage(Path source,Path assetRoot,Runner runner)throws IOException{
        Map<String,Bundle> result=new LinkedHashMap<>();
        if(!Files.exists(source))return result;
        check(Files.isDirectory(source)&&!link(source),"jamesRules must be a normal directory.");
        Set<String> names=new HashSet<>();
        for(Path file:files(source,"")){
            runner.active();
            String leaf=file.getFileName().toString();
            if(!leaf.endsWith(".jrule")&&!leaf.endsWith(".jms"))continue;
            check(file.getParent().equals(source)&&!link(file),"Rule modules must be regular files directly inside jamesRules.");
            String name=leaf.substring(0,leaf.lastIndexOf('.'));
            check(NAME.matcher(name).matches(),"Invalid game module name: "+leaf);
            check(names.add(name.toLowerCase(Locale.ROOT)),"Duplicate JMS module. Keep one .jrule or .jms per name: "+name);
            check(result.size()<MAX_MODULES,"At most 64 game modules per project.");
            try{
                byte[] bytes=leaf.endsWith(".jrule")?compile(readSource(file)).module():readModule(file);
                JmsProgram vm=JmsProgram.read(bytes);
                String path=PREFIX+name+".jms";
                Path dest=assetRoot.resolve(path);
                dir(dest.getParent());Files.write(dest,bytes,StandardOpenOption.CREATE_NEW);
                result.put("assets/"+path,new Bundle(name,sha().digest(bytes),vm.exports().size()));
                runner.say("James VM  /  "+name+".jms  /  "+vm.exports().size()+" rules  /  "+bytes.length+" bytes");
            }catch(IOException e){throw error(leaf+"  /  "+msg(e));}
        }
        return result;
    }
    static String summary(JmsProgram program){
        StringBuilder s=new StringBuilder("JMS 1  /  "+program.exports().size()+" rules\n");
        for(String rule:program.exports()){
            s.append(rule).append("  /  ").append(program.arity(rule)).append(" inputs  /  ").append(program.instructions(rule))
                .append(" instructions  /  stack ").append(program.stackLimit(rule)).append('\n');
        }
        return s.toString();
    }
}
