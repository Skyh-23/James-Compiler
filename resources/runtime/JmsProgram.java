package io.james.runtime;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * JMS version 1. A small, pure numeric game-rule VM shared by desktop and Android.
 * Instructions cannot access host services, call other programs or run loops.
 */
public final class JmsProgram {
    public static final int MAGIC=0x4a4d5301;
    public static final int MAX_BYTES=262144, MAX_RULES=64, MAX_ARGS=16, MAX_CODE=8192, MAX_STACK=64;
    public static final int CONST=1, ARG=2, NEG=3, NOT=4, BOOL=5,
        ADD=16, SUB=17, MUL=18, DIV=19, REM=20, MIN=21, MAX=22, CLAMP=23,
        EQ=32, NE=33, LT=34, LE=35, GT=36, GE=37, JZ=48, JMP=49, RET=63;
    private final Map<String,Rule> rules=new LinkedHashMap<>();

    private JmsProgram(){}
    private static void require(boolean ok,String why)throws IOException{
        if(!ok)throw new IOException("Invalid JMS module. "+why);
    }
    private static MessageDigest sha(){
        try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    public static JmsProgram read(byte[] contents)throws IOException{
        require(contents!=null && contents.length>=40 && contents.length<=MAX_BYTES,"Unexpected length.");
        byte[] data=contents.clone();
        int payload=data.length-32;
        MessageDigest digest=sha();digest.update(data,0,payload);
        require(MessageDigest.isEqual(digest.digest(),Arrays.copyOfRange(data,payload,data.length)),"Checksum mismatch.");
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(data,0,payload));
        JmsProgram p=new JmsProgram();
        try{
            require(in.readInt()==MAGIC,"Unknown header or version.");
            require(in.readUnsignedByte()==0,"Unsupported flags.");
            int count=in.readUnsignedByte();
            require(count>0&&count<=MAX_RULES,"Rule count out of bounds.");
            for(int i=0;i<count;i++){
                int size=in.readUnsignedByte();
                require(size>=1&&size<=48,"Bad rule name length.");
                byte[] name=new byte[size];in.readFully(name);
                String id=new String(name,StandardCharsets.US_ASCII);
                require(id.matches("[A-Za-z_][A-Za-z_0-9]{0,47}")&&!p.rules.containsKey(id),"Invalid or duplicate rule name.");
                int args=in.readUnsignedByte(), length=in.readUnsignedShort();
                require(args<=MAX_ARGS&&length>0&&length<=MAX_CODE,"Rule bounds exceeded.");
                byte[] code=new byte[length];in.readFully(code);
                p.rules.put(id,new Rule(args,code));
            }
            require(in.read()==-1,"Trailing bytes after rule table.");
        }catch(EOFException e){throw new IOException("Invalid JMS module. Truncated table.",e);}
        return p;
    }
    public Set<String> exports(){return Collections.unmodifiableSet(rules.keySet());}
    public int arity(String rule){return find(rule).arity;}
    public int instructions(String rule){return find(rule).count;}
    public int stackLimit(String rule){return find(rule).stack;}
    private Rule find(String name){
        Rule r=rules.get(name);
        if(r==null)throw new IllegalArgumentException("Unknown game rule: "+name);
        return r;
    }
    public long run(String name,long... inputs){
        Rule rule=find(name);
        if(inputs==null||inputs.length!=rule.arity)throw new IllegalArgumentException(name+" needs "+rule.arity+" arguments.");
        return rule.run(inputs);
    }

    private static final class Rule {
        final int arity;
        final byte[] code;
        int stack,count;
        Rule(int arity,byte[] code)throws IOException{
            this.arity=arity;this.code=code;
            validate();
        }
        private static void edge(int[] depth,int to,int value)throws IOException{
            require(to>=0&&to<depth.length,"Jump leaves the rule.");
            require(depth[to]<0||depth[to]==value,"Inconsistent stack at a branch merge.");
            depth[to]=value;
        }
        /**
         * Traverse instructions in order. All control-flow edges point forward, so
         * every incoming stack height is known by the time we reach an instruction.
         */
        private void validate()throws IOException{
            int[] depth=new int[code.length];Arrays.fill(depth,-1);depth[0]=0;
            ByteBuffer in=ByteBuffer.wrap(code);
            boolean returned=false;
            while(in.hasRemaining()){
                int pc=in.position(),height=depth[pc],op=in.get()&255,needed,produced=1,operand=0;
                count++;
                require(height>=0,"Unreachable instruction.");
                switch(op){
                    case CONST:needed=0;operand=8;break;
                    case ARG:needed=0;operand=1;break;
                    case NEG:case NOT:case BOOL:needed=1;break;
                    case ADD:case SUB:case MUL:case DIV:case REM:case MIN:case MAX:
                    case EQ:case NE:case LT:case LE:case GT:case GE:needed=2;break;
                    case CLAMP:needed=3;break;
                    case JZ:needed=1;operand=2;produced=0;break;
                    case JMP:needed=0;operand=2;produced=0;break;
                    case RET:
                        require(height==1 && !in.hasRemaining(),"A rule must end with exactly one result.");
                        returned=true;continue;
                    default:throw new IOException("Invalid JMS module. Unknown instruction at "+pc+".");
                }
                require(in.remaining()>=operand,"Truncated operand.");
                int after=in.position()+operand;
                for(int i=pc+1;i<after;i++)require(depth[i]==-1,"Jump into an operand.");
                require(height>=needed,"Stack underflow.");
                height+=produced-needed;
                require(height<=MAX_STACK,"Stack limit exceeded.");
                stack=Math.max(stack,height);
                if(op==ARG)require((code[pc+1]&255)<arity,"Argument index out of range.");
                if(op==JZ||op==JMP){
                    int target=in.getShort()&65535;
                    require(target>=after&&target<code.length,"Only forward branches within the rule are allowed.");
                    edge(depth,target,height);
                }
                in.position(after);
                if(op!=JMP)edge(depth,after,height);
            }
            require(returned,"Missing return instruction.");
        }
        long run(long[] args){
            long[] values=new long[stack];
            ByteBuffer pc=ByteBuffer.wrap(code);
            int sp=0;
            try{
                for(int steps=0;steps<count;steps++){
                    int op=pc.get()&255;
                    switch(op){
                        case CONST:values[sp++]=pc.getLong();continue;
                        case ARG:values[sp++]=args[pc.get()&255];continue;
                        case NEG:values[sp-1]=Math.negateExact(values[sp-1]);continue;
                        case NOT:values[sp-1]=values[sp-1]==0?1:0;continue;
                        case BOOL:values[sp-1]=values[sp-1]!=0?1:0;continue;
                        case CLAMP:{
                            long high=values[--sp],low=values[--sp];
                            if(low>high)throw new IllegalArgumentException("Reversed clamp bounds.");
                            values[sp-1]=Math.min(high,Math.max(low,values[sp-1]));continue;
                        }
                        case JZ:{int target=pc.getShort()&65535;if(values[--sp]==0)pc.position(target);continue;}
                        case JMP:pc.position(pc.getShort()&65535);continue;
                        case RET:return values[0];
                        default:break;
                    }
                    long rhs=values[--sp],lhs=values[sp-1],out;
                    switch(op){
                        case ADD:out=Math.addExact(lhs,rhs);break;
                        case SUB:out=Math.subtractExact(lhs,rhs);break;
                        case MUL:out=Math.multiplyExact(lhs,rhs);break;
                        case DIV:
                            if(lhs==Long.MIN_VALUE&&rhs==-1)throw new ArithmeticException("Division overflow.");
                            out=lhs/rhs;break;
                        case REM:out=lhs%rhs;break;
                        case MIN:out=Math.min(lhs,rhs);break;
                        case MAX:out=Math.max(lhs,rhs);break;
                        case EQ:out=lhs==rhs?1:0;break;
                        case NE:out=lhs!=rhs?1:0;break;
                        case LT:out=lhs<rhs?1:0;break;
                        case LE:out=lhs<=rhs?1:0;break;
                        case GT:out=lhs>rhs?1:0;break;
                        case GE:out=lhs>=rhs?1:0;break;
                        default:throw new SecurityException("Invalid game-rule instruction.");
                    }
                    values[sp-1]=out;
                }
                throw new SecurityException("JMS instruction limit exceeded.");
            }finally{Arrays.fill(values,0L);}
        }
    }
}
