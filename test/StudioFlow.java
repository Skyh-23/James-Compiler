package james;

import java.awt.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import javax.swing.*;
import static james.Tools.*;

/** Drive the actual Swing controls without bringing a window to the foreground. */
public final class StudioFlow {
    static Studio panel;
    private static Object get(String name){
        try{
            var field=Studio.class.getDeclaredField(name);
            field.setAccessible(true);return field.get(panel);
        }catch(Exception ex){throw new AssertionError(ex);}
    }
    static JTextField field(String name){return (JTextField)get(name);}
    static JButton button(Container p,String label){
        for(Component comp:p.getComponents()){
            if(comp instanceof JButton b && label.equals(b.getText()) && b.getPreferredSize().height==44)return b;
            if(comp instanceof Container container){JButton found=button(container,label);if(found!=null)return found;}
        }
        return null;
    }
    static void awaitJob()throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(150);
        boolean[] running={true};
        while(running[0]&&System.nanoTime()<end){
            Thread.sleep(120);
            SwingUtilities.invokeAndWait(()->running[0]=(Boolean)get("busy"));
        }
        if(running[0])throw new AssertionError("Worker did not complete.");
    }
    static void title(String text){
        if(!text.equals(((JLabel)get("resultTitle")).getText()))throw new AssertionError(((JTextArea)get("terminal")).getText());
    }
    public static void main(String[] args)throws Exception{
        Path temp=Files.createTempDirectory("james-tmp-").toRealPath();
        char[] password=Identity.generatePassword();
        try{
            Identity id=Identity.create(temp.resolve("desktop-test.p12"),password,new Runner(System.out::println));
            Path src=temp.resolve("Desktop example");
            Blueprints.create(src,"java");
            SwingUtilities.invokeAndWait(()->{
                Design.setup();panel=new Studio();
                field("project").setText(src.toString());
                field("profile").setText(id.file().toString());
                field("pass").setText(new String(password));
                field("access").setText(id.hash());
                ((JButton)get("compile")).doClick();
            });
            awaitJob();
            SwingUtilities.invokeAndWait(()->{
                title("Release verified");
                if(!Files.isRegularFile(Path.of(field("apk").getText())))throw new AssertionError("Missing APK");
                if(((JPasswordField)get("pass")).getPassword().length!=0)throw new AssertionError("Build retained password");
                if(((JTextArea)get("terminal")).getText().contains(new String(password)))throw new AssertionError("Password leaked to log");
                panel.go(2);button(panel,"Verify APK").doClick();
            });
            awaitJob();
            SwingUtilities.invokeAndWait(()->title("APK verified"));
            System.out.println("PASS  Desktop build, password clearing, redaction and independent verification.");
        }finally{Arrays.fill(password,'\0');cleanup(temp,System.out::println);}
    }
}
