package james;

import com.formdev.flatlaf.FlatDarkLaf;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.swing.*;
import javax.swing.border.*;
import static javax.swing.BorderFactory.*;

final class Design {
    static final Color BG=color(0x101419),SIDE=color(0x0c0f13),CARD=color(0x181e25),LINE=color(0x2b353e),EDGE=color(0x343e49),
        FG=color(0xf1f4f7),SECOND=color(0xc4cdd6),MUTED=color(0x96a4b4),MINT=color(0x79e3b5),INK=color(0x092a20),
        FIELD=color(0x10151b),TINT=color(0x1c342d),RED=color(0xff9d87),BLUE=color(0x96bdf8);
    static Color color(int value){return new Color(value);}
    static String hex(Color c){return String.format("#%06x",c.getRGB()&0xffffff);}
    static Font font(int size,boolean bold){return new Font(Tools.WINDOWS?(bold?"Segoe UI Semibold":"Segoe UI"):"SansSerif",Tools.WINDOWS?Font.PLAIN:bold?Font.BOLD:Font.PLAIN,size);}
    static Font mono(int size){return new Font(Tools.WINDOWS?"Consolas":"Monospaced",Font.PLAIN,size);}
    static void setup(){
        System.setProperty("flatlaf.useWindowDecorations","false");
        FlatDarkLaf.setup();
        UIManager.put("defaultFont",font(14,false));
        UIManager.put("Panel.background",BG);
        UIManager.put("Label.foreground",FG);
        UIManager.put("Button.arc",12);UIManager.put("Component.arc",12);UIManager.put("TextComponent.arc",12);
        UIManager.put("Component.focusWidth",1);UIManager.put("Component.innerFocusWidth",0);
        UIManager.put("Component.focusColor",MINT);UIManager.put("Component.focusedBorderColor",MINT);
        UIManager.put("Component.borderColor",EDGE);UIManager.put("Button.borderColor",EDGE);
        UIManager.put("TextField.background",FIELD);UIManager.put("PasswordField.background",FIELD);
        UIManager.put("TextField.foreground",FG);UIManager.put("PasswordField.foreground",FG);
        UIManager.put("TextField.placeholderForeground",color(0x8392a3));
        UIManager.put("TextField.margin",new Insets(6,10,6,10));
        UIManager.put("PasswordField.margin",new Insets(6,10,6,10));
        UIManager.put("PasswordField.showRevealButton",true);
        UIManager.put("ComboBox.background",FIELD);UIManager.put("ComboBox.foreground",FG);UIManager.put("ComboBox.padding",new Insets(4,10,4,8));
        UIManager.put("ComboBox.buttonBackground",FIELD);UIManager.put("ComboBox.buttonEditableBackground",FIELD);
        UIManager.put("CheckBox.icon.selectedBackground",MINT);UIManager.put("CheckBox.icon.checkmarkColor",INK);UIManager.put("CheckBox.icon.focusedSelectedBackground",MINT);
        UIManager.put("CheckBox.foreground",SECOND);
        UIManager.put("ScrollBar.width",10);UIManager.put("ScrollBar.thumbArc",10);
        UIManager.put("OptionPane.messageFont",font(14,false));
        UIManager.put("ProgressBar.arc",12);UIManager.put("ProgressBar.foreground",MINT);
        UIManager.put("TextComponent.selectionBackground",color(0x265744));
        UIManager.put("ToolTip.background",color(0x242e39));UIManager.put("ToolTip.foreground",FG);
    }
    static JLabel text(String s,int size,Color color,boolean bold){
        JLabel l=new JLabel(s);l.setFont(font(size,bold));l.setForeground(color);return l;
    }
    static JLabel body(String s){return text(s,14,SECOND,false);}
    static JLabel small(String s){return text(s,13,MUTED,false);}
    static JLabel label(String s){return text(s,13,SECOND,true);}
    static JLabel title(String s){return text(s,18,FG,true);}
    static JLabel caption(String s){JLabel l=text(s,11,MUTED,true);l.setFont(mono(12));return l;}
    static JLabel lines(String s){
        return text("<html>"+s+"</html>",13,MUTED,false);
    }
    static JPanel blank(LayoutManager layout){JPanel p=new JPanel(layout);p.setOpaque(false);return p;}
    static JPanel row(Component left,Component right,int gap){
        JPanel p=blank(new BorderLayout(gap,0));p.add(left,BorderLayout.CENTER);p.add(right,BorderLayout.EAST);return p;
    }
    static JPanel lead(Component left,Component right,int gap){
        JPanel p=blank(new BorderLayout(gap,0));p.add(left,BorderLayout.WEST);p.add(right,BorderLayout.CENTER);return p;
    }
    static JPanel pair(Component a, Component b,int gap){
        JPanel p=blank(new GridLayout(1,2,gap,0));p.add(a);p.add(b);return p;
    }
    static JPanel pad(Component child,int y,int x){
        JPanel p=blank(new BorderLayout());p.setBorder(createEmptyBorder(y,x,y,x));p.add(child);return p;
    }
    static JPanel line(){
        JPanel p=new JPanel();p.setBackground(LINE);p.setPreferredSize(new Dimension(1,1));return p;
    }
    static <T extends JComponent>T height(T comp,int h){
        comp.setPreferredSize(new Dimension(comp.getPreferredSize().width,h));return comp;
    }
    static JPanel col(Object... parts){
        JPanel p=blank(new GridBagLayout());
        GridBagConstraints c=new GridBagConstraints();c.gridx=0;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.anchor=GridBagConstraints.NORTHWEST;
        for(Object o:parts){
            if(o==null)continue;
            if(o instanceof Integer gap)p.add(Box.createVerticalStrut(gap),c);
            else p.add((Component)o,c);
        }
        c.weighty=1;c.fill=GridBagConstraints.BOTH;p.add(Box.createGlue(),c);
        return p;
    }
    static JPanel card(Component child){
        JPanel p=new Rounded(CARD,LINE,17);p.setBorder(createEmptyBorder(16,20,17,20));p.add(child);return p;
    }
    static JPanel section(String name, String icon,Component body){
        JLabel l=title(name);l.setIcon(new Glyph(icon,MINT,19));l.setIconTextGap(10);
        return card(col(l,12,body));
    }
    static JTextField input(String hint){
        JTextField f=new JTextField();f.setColumns(8);f.setFont(font(14,false));f.putClientProperty("JTextField.placeholderText",hint);return height(f,39);
    }
    static JPasswordField password(){
        JPasswordField f=new JPasswordField();f.setColumns(8);f.putClientProperty("JTextField.placeholderText","Signing password");return height(f,39);
    }
    static JButton button(String name,String icon,Runnable action){
        JButton b=new JButton(name);b.setFont(font(13,true));b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.putClientProperty("FlatLaf.style","arc: 11; margin: 5,13,5,13; background: #232c36; foreground: #e3ebf2; hoverBackground: #2d3946; borderColor: #35414f; focusedBorderColor: #79e3b5;");
        if(icon!=null){b.setIcon(new Glyph(icon,SECOND,16));b.setIconTextGap(7);}
        b.addActionListener(e->action.run());return height(b,39);
    }
    static JButton action(String title,String icon,Runnable action){
        JButton b=button(title,null,action);
        b.putClientProperty("FlatLaf.style","arc: 11; margin: 6,19,6,19; background: #79e3b5; foreground: #092a20; hoverBackground: #98f4cc; pressedBackground: #5acb9d; borderColor: #79e3b5; focusedBorderColor: #eafff3; disabledBackground: #254338; disabledText: #8ba99c;");
        b.setIcon(new Glyph(icon,INK,17));b.setIconTextGap(8);b.setFont(font(15,true));
        b.setPreferredSize(null);b.setPreferredSize(new Dimension(Math.max(164,b.getPreferredSize().width+9),44));return b;
    }
    static JButton link(String name,Runnable action){
        JButton b=button(name,null,action);
        b.putClientProperty("FlatLaf.style","arc: 10; margin: 1,4,1,4; background: #181e25; foreground: #79e3b5; hoverBackground: #25342f; borderWidth: 0; focusWidth: 0;");
        return height(b,25);
    }
    static JLabel badge(String value){
        JLabel l=text(value,12,MINT,true);
        l.setIcon(new Glyph("check",MINT,15));l.setIconTextGap(6);l.setHorizontalAlignment(SwingConstants.CENTER);return l;
    }
    static class Rounded extends JPanel {
        final Color fill,stroke;final int arc;
        Rounded(Color bg,Color border,int radius){super(new BorderLayout());fill=bg;stroke=border;arc=radius;setOpaque(false);}
        @Override protected void paintComponent(Graphics g){
            Graphics2D d=(Graphics2D)g.create();smooth(d);
            d.setColor(fill);d.fillRoundRect(0,0,getWidth()-1,getHeight()-1,arc,arc);
            if(stroke!=null){d.setColor(stroke);d.drawRoundRect(0,0,getWidth()-1,getHeight()-1,arc,arc);}d.dispose();
            super.paintComponent(g);
        }
    }
    static void smooth(Graphics2D g){
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
    }
    static void mark(Graphics2D g,int size) {
        smooth(g);g.scale(size/48.0,size/48.0);
        g.setColor(MINT);g.fill(new RoundRectangle2D.Double(0,0,48,48,14,14));
        g.setColor(INK);
        Path2D.Double path=new Path2D.Double();
        path.moveTo(22,10);path.lineTo(37,10);path.lineTo(32,30);path.curveTo(29,42,13,41,9,30);
        path.lineTo(16,26);path.curveTo(18,32,23,33,25,28);path.lineTo(28,17);path.lineTo(20,17);path.closePath();g.fill(path);
        path.reset();path.moveTo(12,11);path.lineTo(19,11);path.lineTo(17,17);path.lineTo(10,17);path.closePath();g.fill(path);
    }
    static BufferedImage logo(int size){
        BufferedImage img=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=img.createGraphics();mark(g,size);g.dispose();return img;
    }
    static final class Glyph implements Icon {
        final String name;final Color color;final int size;
        Glyph(String name,Color c,int s){this.name=name;color=c;size=s;}
        public int getIconWidth(){return size;}public int getIconHeight(){return size;}
        static void path(Graphics2D d,double... x){
            Path2D.Double p=new Path2D.Double();p.moveTo(x[0],x[1]);
            for(int i=2;i<x.length;i+=2)p.lineTo(x[i],x[i+1]);d.draw(p);
        }
        public void paintIcon(Component c,Graphics g,int x,int y){
            Graphics2D d=(Graphics2D)g.create();d.translate(x,y);smooth(d);d.scale(size/24.0,size/24.0);
            d.setColor(color);d.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch(name){
                case "folder" -> {path(d,2,7,2,5,9,5,11,8,22,8,22,20,2,20,2,7);d.drawLine(2,10,22,10);}
                case "build" -> {path(d,12,2,22,7,12,12,2,7,12,2);path(d,2,12,12,17,22,12);path(d,2,17,12,22,22,17);}
                case "key" -> {d.drawOval(2,3,11,11);path(d,11.5,12,21,21,22,17,18,17,18,14,15,14);d.drawOval(6,7,2,2);}
                case "shield" -> {Path2D.Double p=new Path2D.Double();p.moveTo(12,2);p.lineTo(21,5);p.lineTo(21,11);p.curveTo(21,16,17,20,12,22);p.curveTo(7,20,3,16,3,11);p.lineTo(3,5);p.closePath();d.draw(p);path(d,8,11,11,14,16,9);}
                case "terminal" -> {d.drawRoundRect(2,4,20,16,3,3);path(d,6,9,9,12,6,15);d.drawLine(12,15,17,15);}
                case "tools" -> {d.drawRoundRect(5,5,14,14,3,3);d.drawRect(9,9,6,6);for(int a:new int[]{9,15}){d.drawLine(a,2,a,5);d.drawLine(a,19,a,22);d.drawLine(2,a,5,a);d.drawLine(19,a,22,a);}}
                case "file" -> {path(d,5,2,15,2,20,7,20,22,5,22,5,2);path(d,14,2,14,8,20,8);path(d,9,13,16,13);path(d,9,17,14,17);}
                case "check" -> path(d,4,12,10,18,20,6);
                case "rules" -> {path(d,7,6,1.5,12,7,18);path(d,17,6,22.5,12,17,18);path(d,14,3,10,21);}
                case "plus" -> {d.drawLine(4,12,20,12);d.drawLine(12,4,12,20);}
                case "arrow" -> {d.drawLine(3,12,21,12);path(d,14,5,21,12,14,19);}
                case "play" -> {Path2D.Double p=new Path2D.Double();p.moveTo(6,3);p.lineTo(21,12);p.lineTo(6,21);p.closePath();d.fill(p);}
                case "copy" -> {d.drawRoundRect(8,8,13,14,2,2);path(d,4,16,2,16,2,2,15,2,15,4);}
                case "close" -> {d.drawLine(5,5,19,19);d.drawLine(5,19,19,5);}
                case "lock" -> {d.drawRoundRect(4,10,16,11,3,3);d.drawArc(7,2,10,13,0,180);d.drawLine(12,14,12,17);}
                case "sync" -> {d.drawArc(3,3,18,18,40,290);path(d,20,3,20,9,14,9);}
                case "package" -> {path(d,12,2,22,7,22,17,12,22,2,17,2,7,12,2);path(d,2,7,12,12,22,7);path(d,12,12,12,22);d.drawLine(7,5,17,10);}
                default -> d.drawOval(3,3,18,18);
            }
            d.dispose();
        }
    }
}
