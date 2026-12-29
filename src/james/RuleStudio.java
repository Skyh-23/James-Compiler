package james;

import io.james.runtime.JmsProgram;
import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.*;
import static james.Design.*;
import static james.Tools.*;

/** Local editor, validator and dry-run view for the same interpreter used on Android. */
final class RuleStudio {
    final JPanel body,header,footer;
    final JTextPane editor=new JTextPane();
    final JComboBox<String> selector=new JComboBox<>();
    final JTextField arguments=input("100, 1");
    final JLabel value=text("—",36,MINT,true);
    final JLabel filename=title("Test.jrule"),format=small(""),names=small(""),metrics=small(""),status=body(""),detail=small("");
    final JTextArea note=new JTextArea();
    final JButton save,export,run;
    final javax.swing.Timer timer=new javax.swing.Timer(280,e->compileNow());
    private Path path;
    private byte[] data;
    private JmsProgram program;
    private Map<String,List<String>> labels=new LinkedHashMap<>();
    private boolean changing,binary,dirty;
    private static final Pattern LEX=Pattern.compile("//[^\\n]*|\\b(?:rule|min|max|clamp)\\b|\\b[0-9]+\\b|\\b[A-Za-z_]\\w*(?=\\s*\\()");
    private static String example(){
        try{return resource("templates/Test.jrule");}catch(IOException ex){throw new IllegalStateException(ex);}
    }
    RuleStudio(){
        editor.setBackground(FIELD);editor.setForeground(SECOND);editor.setCaretColor(MINT);
        editor.setBorder(new EmptyBorder(15,15,15,15));editor.setFont(mono(15));
        editor.putClientProperty("JEditorPane.honorDisplayProperties",Boolean.TRUE);
        editor.getAccessibleContext().setAccessibleName("Game rule source");
        arguments.setFont(mono(15));arguments.setText("100, 1");arguments.getAccessibleContext().setAccessibleName("Numeric inputs");
        height(selector,39);selector.getAccessibleContext().setAccessibleName("Rule");
        note.setEditable(false);note.setOpaque(false);note.setForeground(MUTED);note.setFont(font(13,false));
        note.setLineWrap(true);note.setWrapStyleWord(true);note.setRows(3);note.setColumns(18);
        run=Design.action("Run rule","play",this::runNow);
        save=button("Save source","file",()->save(false));
        export=button("Export .jms","package",()->save(true));
        header=row(button("Example",null,()->{if(mayDiscard())loadText(null,example());}),
                   button("Open file","folder",this::open),8);
        JScrollPane sheet=new JScrollPane(editor);sheet.setPreferredSize(new Dimension(240,302));sheet.setMinimumSize(new Dimension(160,210));
        sheet.setBorder(BorderFactory.createLineBorder(EDGE));sheet.getViewport().setBackground(FIELD);
        filename.setIcon(new Glyph("file",MINT,18));filename.setIconTextGap(9);
        JPanel actions=row(lead(save,new JLabel(),0),export,7);
        JPanel left=card(col(row(filename,format,8),15,sheet,16,actions));
        JLabel result=caption("RETURN VALUE");value.setFont(mono(35));
        Rounded output=new Rounded(FIELD,LINE,14);output.setBorder(new EmptyBorder(11,14,11,14));output.add(col(result,3,value,3,metrics));
        JPanel right=card(col(title("Test a rule"),16,label("Rule"),5,selector,13,label("Inputs"),5,arguments,6,names,16,run,16,output,13,note));
        right.setPreferredSize(new Dimension(290,right.getPreferredSize().height));
        JPanel help=lead(new JLabel(new Glyph("shield",MINT,19)),
            col(text("Android integration",14,FG,true),4,lines("Save the source under <b>jamesRules</b> in your app. The APK build compiles and signs the module.<br>Keep one source or compiled file per module name.")),12);
        body=col(row(left,right,16),14,card(help),14);
        status.setFont(font(14,true));status.setIconTextGap(7);
        footer=col(status,3,detail);
        timer.setRepeats(false);
        editor.getDocument().addDocumentListener(new DocumentListener(){
            void edit(){if(changing)return;dirty=true;invalidate();timer.restart();}
            public void insertUpdate(DocumentEvent e){edit();}
            public void removeUpdate(DocumentEvent e){edit();}
            public void changedUpdate(DocumentEvent e){}
        });
        selector.addActionListener(e->{if(!changing)changeRule(true);});
        arguments.addActionListener(e->runNow());
        arguments.getDocument().addDocumentListener(Studio.changed(()->{if(!changing)value.setText("—");}));
        loadText(null,example());
    }
    private void invalidate(){
        program=null;data=null;export.setEnabled(false);run.setEnabled(false);value.setText("—");
        filename.setText(fileLabel());format.setText("Compiling…");
    }
    private String fileLabel(){return (path==null?"Test.jrule":path.getFileName().toString())+(dirty?" *":"");}
    private void signal(boolean good,String title,String text){
        Color c=good?MINT:RED;
        status.setText(title);status.setForeground(c);status.setIcon(new Glyph(good?"check":"close",c,15));
        detail.setText(text);detail.setToolTipText(text);
    }
    private void changeRule(boolean useDefault){
        String selected=(String)selector.getSelectedItem();
        if(program==null||selected==null)return;
        int n=program.arity(selected);
        List<String> params=labels.get(selected);
        names.setText(n==0?"No inputs required":params==null?n+" integers, comma separated":String.join(", ",params));
        names.setToolTipText(names.getText());arguments.setEnabled(n>0);
        metrics.setText(program.instructions(selected)+" instructions   /   stack "+program.stackLimit(selected));
        if(useDefault){
            String init=n==0?"":n==2&&selected.equals("reward")?"100, 1":n==1&&selected.equals("purchase")?"100":
                n==2&&selected.equals("points")?"3, 2":String.join(", ",Collections.nCopies(n,"0"));
            arguments.setText(init);
        }
        evaluate();
    }
    private void evaluate(){
        if(program==null||selector.getSelectedItem()==null)return;
        try{
            String input=arguments.getText().trim();
            String[] parts=input.isEmpty()?new String[0]:input.split("[\\s,]+",-1);
            if(parts.length>JmsProgram.MAX_ARGS)throw new IllegalArgumentException("Enter at most 16 integers.");
            long[] numbers=new long[parts.length];
            for(int i=0;i<parts.length;i++)numbers[i]=Long.parseLong(parts[i]);
            long result=program.run((String)selector.getSelectedItem(),numbers);
            String string=Long.toString(result);
            value.setFont(mono(string.length()>14?17:string.length()>10?24:35));value.setText(string);value.setForeground(MINT);
            note.setText("Runs locally with signed 64-bit integers. Change the inputs and run again.");
            note.setForeground(MUTED);
        }catch(Exception ex){
            value.setText("—");note.setForeground(RED);
            note.setText(ex instanceof NumberFormatException?"Use whole numbers separated by commas.":msg(ex));
        }
    }
    void runNow(){
        if(!binary&&timer.isRunning()){timer.stop();compileNow();}
        evaluate();
    }
    boolean unsavedIn(Project project){
        return dirty&&path!=null&&path.getParent().equals(project.rules());
    }
    private void showProgram(JmsProgram vm,byte[] module){
        changing=true;
        String old=(String)selector.getSelectedItem();int oldArity=program==null?-1:program.arity(old);
        program=vm;data=module;
        String choice=old!=null&&program.exports().contains(old)?old:program.exports().contains("reward")?"reward":program.exports().iterator().next();
        selector.setModel(new DefaultComboBoxModel<>(program.exports().toArray(String[]::new)));selector.setSelectedItem(choice);
        changing=false;
        format.setText(data.length+" bytes");run.setEnabled(true);export.setEnabled(!binary);
        filename.setText(fileLabel());filename.setToolTipText(path==null?"Built-in example":path.toString());
        int n=program.arity(choice);
        boolean mismatch=oldArity>=0&&oldArity!=n;
        changeRule(old==null||!choice.equals(old)||mismatch);
        signal(true,program.exports().size()+" rules validated","JMS version 1   /   "+(binary?"Module structure checked. Verify the signed APK for publisher identity.":"The source text and argument names are omitted from the compiled module."));
    }
    void compileNow(){
        if(binary)return;
        timer.stop();String text=editor.getText().replace("\r\n","\n");
        try{
            colorize(text);
            RuleCompiler.Result result=RuleCompiler.compile(text);labels.clear();
            for(var rule:result.definitions())labels.put(rule.name(),rule.parameters());
            showProgram(result.program(),result.module());
        }catch(Exception ex){
            invalidate();format.setText("Check source");note.setText(msg(ex));note.setForeground(RED);metrics.setText("");
            signal(false,"Compilation stopped",msg(ex));
        }
    }
    private void colorize(String source){
        if(source.length()>16000)return;
        StyledDocument doc=editor.getStyledDocument();SimpleAttributeSet style=new SimpleAttributeSet();
        StyleConstants.setForeground(style,SECOND);doc.setCharacterAttributes(0,doc.getLength(),style,true);
        Matcher m=LEX.matcher(source);
        while(m.find()){
            String part=m.group();Color color=part.startsWith("//")?MUTED:part.matches("[0-9]+")?color(0xffcb88):part.equals("rule")?BLUE:MINT;
            StyleConstants.setForeground(style,color);doc.setCharacterAttributes(m.start(),part.length(),style,false);
        }
    }
    void loadText(Path file,String text){
        changing=true;binary=false;path=file;dirty=false;timer.stop();editor.setEditable(true);editor.setText(text);editor.setCaretPosition(0);
        selector.removeAllItems();program=null;save.setEnabled(true);changing=false;compileNow();
    }
    void loadModule(Path file,byte[] bytes)throws IOException{
        JmsProgram p=JmsProgram.read(bytes);
        changing=true;timer.stop();binary=true;dirty=false;path=file;program=null;labels.clear();selector.removeAllItems();
        editor.setEditable(false);save.setEnabled(false);
        editor.setText(RuleCompiler.summary(p)+"\nThe module contains numeric instructions.\nEdit its original .jrule file to change the rules.\n");
        editor.setCaretPosition(0);changing=false;showProgram(p,bytes);
    }
    boolean mayDiscard(){
        return !dirty||JOptionPane.showConfirmDialog(body,"Discard unsaved rule edits?","Game rules",JOptionPane.YES_NO_OPTION,JOptionPane.WARNING_MESSAGE)==JOptionPane.YES_OPTION;
    }
    private void open(){
        JFileChooser chooser=new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("James game rules (*.jrule, *.jms)","jrule","jms"));
        if(path!=null)chooser.setCurrentDirectory(path.getParent().toFile());
        if(chooser.showOpenDialog(body)!=JFileChooser.APPROVE_OPTION||!mayDiscard())return;
        Path file=chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        try{
            if(file.toString().endsWith(".jms"))loadModule(file,RuleCompiler.readModule(file));
            else if(file.toString().endsWith(".jrule"))loadText(file,RuleCompiler.readSource(file));
            else throw error("Select a .jrule source file or a .jms module.");
        }catch(Exception ex){signal(false,"Cannot open file",msg(ex));}
    }
    private void save(boolean module){
        if(binary)return;
        if(module){compileNow();if(data==null)return;}
        try{
            String suffix=module?".jms":".jrule";
            JFileChooser chooser=new JFileChooser();chooser.setDialogTitle(module?"Export game module":"Save rule source");
            String base=path==null?"Test":path.getFileName().toString().replaceFirst("\\.jrule$","");
            if(path!=null)chooser.setCurrentDirectory(path.getParent().toFile());
            chooser.setSelectedFile(new File(base+suffix));
            if(chooser.showSaveDialog(body)!=JFileChooser.APPROVE_OPTION)return;
            Path chosen=chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
            if(!chosen.toString().endsWith(suffix))chosen=Path.of(chosen+suffix);
            if(chosen.getParent().getFileName()!=null&&chosen.getParent().getFileName().toString().equalsIgnoreCase("jamesRules")){
                String other=chosen.getFileName().toString().replaceFirst("\\.(jrule|jms)$","")+(module?".jrule":".jms");
                if(Files.exists(chosen.resolveSibling(other)))throw error("A module with this name is already in jamesRules. Choose a different folder.");
            }
            boolean replace=Files.exists(chosen,LinkOption.NOFOLLOW_LINKS);
            if(replace&&JOptionPane.showConfirmDialog(body,"Replace "+chosen.getFileName()+"?","Game rules",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
            byte[] content=module?data:editor.getText().getBytes(StandardCharsets.UTF_8);
            Path temporary=Files.createTempFile(chosen.getParent(),".james-write-",".tmp");
            try{
                Files.write(temporary,content);
                if(replace)Files.move(temporary,chosen,StandardCopyOption.REPLACE_EXISTING);
                else Files.move(temporary,chosen);
            }finally{Files.deleteIfExists(temporary);}
            if(!module){path=chosen;dirty=false;filename.setText(fileLabel());}
            signal(true,module?"Module exported":"Source saved",chosen.toString());
        }catch(Exception ex){signal(false,"Could not save file",msg(ex));}
    }
}
