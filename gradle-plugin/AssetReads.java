package io.james.build;

import com.android.build.api.instrumentation.*;
import org.objectweb.asm.*;

/**
 * AGP project instrumentation for opt-in main/assets encryption. Only typed Android asset
 * reads are redirected. Scope.PROJECT excludes dependency code. Frame types do not change.
 */
public abstract class AssetReads implements AsmClassVisitorFactory<InstrumentationParameters.None> {
    private static final String OWNER="android/content/res/AssetManager";
    private static final String READER="io/james/runtime/JamesAssets";
    @Override public boolean isInstrumentable(ClassData data) {
        return !data.getClassName().startsWith("io.james.runtime.");
    }
    @Override public ClassVisitor createClassVisitor(ClassContext context,ClassVisitor next) {
        return new ClassVisitor(Opcodes.ASM9,next) {
            @Override public MethodVisitor visitMethod(int access,String name,String descriptor,String signature,String[] exceptions) {
                MethodVisitor target=super.visitMethod(access,name,descriptor,signature,exceptions);
                if(target==null)return null;
                return new MethodVisitor(Opcodes.ASM9,target){
                    @Override public void visitMethodInsn(int op,String owner,String method,String desc,boolean iface){
                        if(op==Opcodes.INVOKEVIRTUAL && OWNER.equals(owner)) {
                            if(method.equals("list"))throw new IllegalStateException("AssetManager.list needs an explicit catalog in all-assets mode. See "+context.getCurrentClassData().getClassName());
                            boolean open=method.equals("open")&&(desc.equals("(Ljava/lang/String;)Ljava/io/InputStream;")||desc.equals("(Ljava/lang/String;I)Ljava/io/InputStream;"));
                            boolean fd=method.equals("openFd")&&desc.equals("(Ljava/lang/String;)Landroid/content/res/AssetFileDescriptor;");
                            if(open||fd) {
                                super.visitMethodInsn(Opcodes.INVOKESTATIC,READER,method,"(L"+OWNER+";"+desc.substring(1),false);
                                return;
                            }
                        }
                        super.visitMethodInsn(op,owner,method,desc,iface);
                    }
                };
            }
        };
    }
}
