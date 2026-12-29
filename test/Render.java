package james;

import javax.swing.*;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
public class Render {
    static void layout(Component component){
        if(component instanceof Container c){c.doLayout();for(Component child:c.getComponents())layout(child);}
    }
    static void draw(Studio ui,int width,int height,int page,String output)throws Exception{
        ui.setSize(width,height);ui.go(page);layout(ui);layout(ui);
        BufferedImage image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        ui.printAll(g);g.dispose();ImageIO.write(image,"png",new File(output));
    }
    public static void main(String[] args)throws Exception{
        SwingUtilities.invokeAndWait(()->{
            try{
                Design.setup();Studio ui=new Studio();
                for(int i=0;i<6;i++)draw(ui,1160,785,i,"ui"+i+".png");
                draw(ui,960,615,4,"ui-rules-compact.png");
                draw(ui,960,615,0,"ui-compact.png");
                ImageIO.write(Design.logo(256),"png",new File("mark.png"));
            }catch(Exception ex){throw new RuntimeException(ex);}
        });
    }
}
