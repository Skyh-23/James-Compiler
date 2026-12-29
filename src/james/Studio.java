package james;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import static james.Design.*;
import static james.Tools.*;

final class Studio extends JPanel {
    private final JTextField project=input("Choose a project folder"),destination=input("james-out inside the project"),
        profile=input("Select a James .p12 profile"),access=input("64-digit access hash"),
        apk=input("Choose a signed .apk"),trusted=input("Paste the original access hash"),
        sdk=input("Path to the Android SDK"),contentKey=input("Optional, 32 bytes"),
        lookupKey=input("Select a James .p12 profile");
    private final JPasswordField pass=password(),lookupPass=password();
    private final JComboBox<String> backend=new JComboBox<>(new String[]{"Auto-detect","Android SDK","Gradle",".NET Android"});
    private final JCheckBox allAssets=toggle("Protect Java / Kotlin assets"),requireAssets=toggle("Require protected assets"),offline=toggle("Use cached dependencies only");
    private final CardLayout routes=new CardLayout();
    private final JPanel pages=blank(routes);
    private final RuleStudio rules=new RuleStudio();
    private final List<JButton> nav=new ArrayList<>(),locked=new ArrayList<>();
    private final JLabel hint=small("Choose a folder or create a sample to begin.");
    private final JLabel resultTitle=title("Ready to build"),resultHint=small("Completed tasks and diagnostics appear here.");
    private final JLabel toolState=small("SDK not selected"),assetHint=small("Uses files in jamesAssets");
    private final JTextArea terminal=new JTextArea(),doctorInfo=new JTextArea();
    private final JProgressBar progress=new JProgressBar();
    private final JButton openFolder=button("Open folder","folder",this::openResult),cancel=button("Cancel","close",this::cancelOperation);
    private final JButton compile=Design.action("Compile & sign","play",this::compile);
    private final javax.swing.Timer inspectTimer=new javax.swing.Timer(340,e->inspect());
    private Tools.Runner runner;
    private Path lastResult;
    private boolean busy;
    private int page;
    private long scan;
    static final String[] NAV={"Build APK","Signing keys","Verify APK","Build log","Game rules","Toolchains"};
    static final String[] ICONS={"build","key","shield","terminal","rules","tools"};

    static void launch(){launch(null,null);}
    static void launch(Path source,Path output){
        SwingUtilities.invokeLater(()->{
            setup();
            JFrame frame=new JFrame("James Compiler");
            frame.setIconImages(List.of(logo(16),logo(24),logo(32),logo(48),logo(64),logo(128)));
            Studio app=new Studio();
            if(source!=null)app.project.setText(source.toString());
            if(output!=null)app.destination.setText(output.toString());
            frame.setContentPane(app);frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            frame.addWindowListener(new WindowAdapter(){
                @Override public void windowClosing(WindowEvent event){
                    if(app.busy){app.notice("A task is running. Wait for it to finish or cancel the build in Build log.");return;}
                    if(!app.rules.mayDiscard())return;
                    app.pass.setText("");app.lookupPass.setText("");frame.dispose();
                }
            });
            Rectangle available=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            int w=Math.min(1176,available.width),h=Math.min(836,available.height);
            frame.setMinimumSize(new Dimension(Math.min(w,960),Math.min(h,600)));
            frame.setSize(w,h);frame.setLocationRelativeTo(null);frame.setVisible(true);
        });
    }
    Studio(){
        setLayout(new BorderLayout());setBackground(BG);
        add(sidebar(),BorderLayout.WEST);add(pages);
        sdk.setText(sdkPath(null).toString());
        for(JTextField field:List.of(access,trusted))field.setFont(mono(13));
        height(backend,39);
        terminal.setEditable(false);terminal.setBackground(FIELD);terminal.setForeground(SECOND);terminal.setFont(mono(13));
        terminal.setLineWrap(true);terminal.setWrapStyleWord(false);terminal.setBorder(new EmptyBorder(12,12,12,12));terminal.setTabSize(2);
        doctorInfo.setEditable(false);doctorInfo.setOpaque(false);doctorInfo.setLineWrap(true);doctorInfo.setWrapStyleWord(true);
        doctorInfo.setForeground(SECOND);doctorInfo.setFont(mono(14));doctorInfo.setRows(9);
        pages.add(buildPage(),"0");pages.add(keysPage(),"1");pages.add(verifyPage(),"2");pages.add(logPage(),"3");
        pages.add(shell("Game rules","Compile and test a JMS module before building your APK.",rules.header,rules.body,rules.footer),"4");
        pages.add(toolsPage(),"5");
        openFolder.setEnabled(false);cancel.setEnabled(false);
        inspectTimer.setRepeats(false);project.getDocument().addDocumentListener(changed(()->{scan++;inspectTimer.restart();}));
        sdk.getDocument().addDocumentListener(changed(this::updateSdk));
        backend.addActionListener(e->inspect());allAssets.addActionListener(e->inspect());updateSdk();go(0);
    }
    static DocumentListener changed(Runnable action){
        return new DocumentListener(){public void insertUpdate(DocumentEvent e){action.run();}public void removeUpdate(DocumentEvent e){action.run();}public void changedUpdate(DocumentEvent e){action.run();}};
    }
    private static JCheckBox toggle(String title){
        JCheckBox b=new JCheckBox(title);b.setFont(font(13,false));b.setForeground(SECOND);b.setOpaque(false);b.setFocusable(true);b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));return b;
    }
    private JButton task(JButton button){locked.add(button);return button;}
    private JPanel sidebar(){
        JPanel bar=new JPanel(new BorderLayout());bar.setBackground(SIDE);bar.setPreferredSize(new Dimension(200,650));
        bar.setBorder(new EmptyBorder(28,15,20,15));
        JLabel mark=new JLabel(new ImageIcon(logo(39)));
        JPanel logoRow=lead(mark,col(text("James",22,FG,true),caption("COMPILER")),11);
        JPanel head=col(pad(logoRow,0,9),40,pad(caption("WORKSPACE"),0,11),12);
        JPanel list=blank(new GridBagLayout());
        GridBagConstraints c=new GridBagConstraints();c.gridx=0;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.insets=new Insets(0,0,5,0);
        nav.addAll(Collections.nCopies(NAV.length,null));
        for(int i:new int[]{0,4,1,2,3,5}){
            int index=i;
            if(i==5){list.add(pad(line(),14,10),c);}
            JButton b=new JButton(NAV[i]);b.setHorizontalAlignment(SwingConstants.LEFT);b.setIconTextGap(12);b.setFont(font(14,true));height(b,43);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));b.addActionListener(e->go(index));
            nav.set(i,b);list.add(b,c);
        }
        bar.add(col(head,list),BorderLayout.NORTH);
        toolState.setFont(font(13,true));toolState.setIconTextGap(8);
        bar.add(col(pad(toolState,0,7),13,line(),14,pad(row(small("James Compiler"),caption("v"+VERSION),4),0,6)),BorderLayout.SOUTH);
        return bar;
    }
    void go(int index){
        page=index;routes.show(pages,""+page);
        for(int i=0;i<nav.size();i++){
            JButton b=nav.get(i);boolean active=i==page;
            b.setIcon(new Glyph(ICONS[i],active?MINT:MUTED,18));
            b.putClientProperty("FlatLaf.style","arc: 13; margin: 6,12,6,12; borderWidth: 0; focusWidth: 1; background: "+hex(active?TINT:SIDE)+
                "; foreground: "+hex(active?MINT:SECOND)+"; hoverBackground: "+(active?"#244639":"#192029")+"; pressedBackground: #23342e;");
        }
        if(index==5&&!busy)doctor();
    }
    private JPanel shell(String heading,String sub,Component button,Component body,Component footer){
        JPanel root=blank(new BorderLayout(0,0));
        JPanel titleBlock=col(text(heading,28,FG,true),5,small(sub));
        JPanel headingRow=button==null?titleBlock:row(titleBlock,pad(button,7,0),14);
        headingRow.setBorder(new EmptyBorder(22,30,19,30));
        root.add(headingRow,BorderLayout.NORTH);
        class Fit extends JPanel implements Scrollable {
            Fit(){super(new BorderLayout());setOpaque(false);add(body);}
            public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
            public int getScrollableUnitIncrement(Rectangle r,int o,int d){return 20;}
            public int getScrollableBlockIncrement(Rectangle r,int o,int d){return Math.max(20,r.height-20);}
            public boolean getScrollableTracksViewportWidth(){return true;}
            public boolean getScrollableTracksViewportHeight(){return getParent()!=null&&getPreferredSize().height<getParent().getHeight();}
        }
        JScrollPane wrap=new JScrollPane(new Fit(),JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        wrap.setBorder(new EmptyBorder(0,30,0,30));wrap.setOpaque(false);wrap.getViewport().setOpaque(false);wrap.getVerticalScrollBar().setUnitIncrement(20);
        root.add(wrap);
        if(footer!=null){
            JPanel actionBar=blank(new BorderLayout());actionBar.add(line(),BorderLayout.NORTH);
            actionBar.add(pad(footer,16,30),BorderLayout.CENTER);root.add(actionBar,BorderLayout.SOUTH);
        }else root.setBorder(new EmptyBorder(0,0,24,0));
        return root;
    }
    private JPanel field(String name,Component input){return col(label(name),6,input);}
    private JPanel chooser(JTextField f,String type){return row(f,button("Browse",null,()->choose(f,type)),8);}
    private JPanel feature(String icon,String name,String line1,String line2){
        Rounded token=new Rounded(TINT,null,12);token.add(new JLabel(new Glyph(icon,MINT,18)));token.setPreferredSize(new Dimension(34,34));
        JPanel block=col(text(name,14,FG,true),3,small(line1),small(line2));
        return lead(col(token),block,11);
    }
    private JPanel buildPage(){
        JPanel source=section("Source project","folder",col(
            field("Project folder",chooser(project,"dir")),10,
            field("Build system",backend),10,
            field("Output folder",chooser(destination,"dir"))));
        JPanel signing=section("Signing profile","key",col(
            row(label("Key file"),link("Create profile",this::createKey),8),3,chooser(profile,"p12"),9,
            row(label("Access hash"),link("Find hash",()->{lookupKey.setText(profile.getText());go(1);}),8),3,access,9,
            field("Password",pass)));
        JPanel left=col(source,15,signing);
        JPanel protections=card(col(title("Release protection"),19,
            feature("shield","Dual signatures","Android v2 + v3 and","ML-DSA-65 file verification"),17,line(),17,
            feature("lock","Encrypted assets","AES-256-GCM for files","in the protected folder"),17,line(),17,
            feature("tools","Runtime checks","Signer and file checks","while the app is active")));
        JPanel assets=card(col(row(title("Build options"),link("More",this::advanced),3),13,
            allAssets,6,requireAssets,6,offline,11,line(),11,assetHint));
        allAssets.setToolTipText("Rewrite standard app-module AssetManager reads in the staged Java or Gradle project.");
        requireAssets.setToolTipText("Stop if no protected files are found.");
        offline.setToolTipText("Use locally cached Gradle and NuGet dependencies.");
        JPanel right=col(protections,15,assets);
        right.setPreferredSize(new Dimension(297,right.getPreferredSize().height));
        JPanel panels=row(left,right,17);panels.setBorder(new EmptyBorder(0,0,12,0));
        JPanel msg=col(text("Signed release APK",14,FG,true),4,hint);
        JPanel footer=row(msg,task(compile),14);
        return shell("Build APK","Compile an Android project and verify the signed release.",
            task(button("New sample","plus",this::newSample)),panels,footer);
    }
    private JPanel keysPage(){
        JPanel gen=section("Create a signing profile","key",col(
            body("<html>Generate an Android signing key, an ML-DSA-65 key<br>and a random password.</html>"),6,
            lines("Store the .p12 file outside your project.<br>Save the password separately."),16,
            lead(task(Design.action("Create profile","plus",this::createKey)),new JLabel(),0)));
        JPanel info=section("Open an existing profile","folder",col(
            field("James key file",chooser(lookupKey,"p12")),14,field("Password",lookupPass),18,
            lead(task(button("Read access hash","key",this::readProfile)),new JLabel(),0)));
        JPanel tips=card(col(title("Keep your update key"),14,lines("Use the same profile to sign every<br>update of an existing app."),15,
            line(),15,lines("The public access hash identifies<br>both signing keys. The password<br>unlocks the private material."),17,
            line(),15,lines("For an existing Android keystore,<br>use the import-key command.<br>The original key stays unchanged.")));
        tips.setPreferredSize(new Dimension(288,tips.getPreferredSize().height));
        return shell("Signing keys","Manage the release identity used by the compiler.",null,row(col(gen,16,info),col(tips),17),null);
    }
    private JPanel verifyPage(){
        JPanel box=section("Release file","package",col(
            field("Signed APK",chooser(apk,"apk")),16,field("Trusted access hash",trusted),7,
            small("Use the value saved when you created the signing profile."),20,
            lead(task(Design.action("Verify APK","shield",this::verify)),new JLabel(),0)));
        JPanel details=section("Verification steps","shield",col(body("Android signatures, certificate identity and ZIP alignment"),10,
            body("ML-DSA-65 and Android-key signatures on the package index"),10,
            body("File names and SHA-256 digests for the indexed APK contents")));
        return shell("Verify APK","Check an existing James release without unlocking a private key.",null,col(box,16,details),null);
    }
    private JPanel logPage(){
        JPanel layout=blank(new BorderLayout(0,12));
        height(progress,6);progress.setValue(0);
        layout.add(col(resultTitle,5,resultHint,14,progress),BorderLayout.NORTH);
        JScrollPane pane=new JScrollPane(terminal);pane.setBorder(BorderFactory.createLineBorder(LINE));
        pane.setPreferredSize(new Dimension(100,330));layout.add(pane);
        layout.setBorder(new EmptyBorder(0,0,14,0));
        JPanel footer=row(lead(button("Back to build",null,()->go(0)),new JLabel(),0),row(cancel,openFolder,10),10);
        return shell("Build log","Compiler output and verification results.",button("Copy log","copy",()->copy(terminal.getText())),layout,footer);
    }
    private JPanel toolsPage(){
        JPanel config=section("Android SDK","tools",col(field("SDK directory",chooser(sdk,"dir")),10,
            small("Use the folder containing build-tools, platforms and platform-tools.")));
        JPanel tools=section("Detected tools","terminal",col(doctorInfo,6,line(),14,
            small("C# needs a .NET SDK with the Android workload. Kotlin and Compose use Gradle.")));
        return shell("Toolchains","Review the tools used by each Android build system.",button("Refresh","sync",this::doctor),col(config,16,tools),null);
    }

    private void updateSdk(){
        boolean found;
        try{found=Files.isDirectory(absolute(sdk.getText()).resolve("build-tools"));}catch(Exception ex){found=false;}
        toolState.setText(found?"Android SDK found":"Set Android SDK");
        toolState.setForeground(found?MINT:RED);toolState.setIcon(new Glyph(found?"check":"tools",found?MINT:RED,15));
    }
    private String selected(){return new String[]{"auto","sdk","gradle","dotnet"}[backend.getSelectedIndex()];}
    private void inspect(){
        long token=++scan;
        String folder=project.getText().trim(),kind=selected();boolean all=allAssets.isSelected();
        if(folder.isBlank()){hint.setText("Choose a folder or create a sample to begin.");assetHint.setText("Uses files in jamesAssets");return;}
        hint.setText("Inspecting source layout…");
        new SwingWorker<String[],Void>(){
            protected String[] doInBackground()throws Exception{
                Project candidate=new Project(absolute(folder),kind,all);
                int count=files(candidate.managed(),"").size();
                int regular=files(candidate.assets(),"").size();
                if(candidate.allAssets)count+=regular;
                int rules=files(candidate.rules(),".jrule").size()+files(candidate.rules(),".jms").size();
                return new String[]{candidate.describe()+(rules==0?"":"  /  "+rules+" JMS module"+(rules==1?"":"s")),count+" protected  /  "+(candidate.allAssets?0:regular)+" regular files",candidate.get("accessHash","")};
            }
            protected void done(){
                if(token!=scan)return;
                try{
                    String[] v=get();hint.setText(v[0]);assetHint.setText(v[1]);hint.setToolTipText(null);
                    if(access.getText().isBlank()&&!v[2].isBlank())access.setText(v[2]);
                }catch(Exception e){hint.setText("Check project settings");hint.setToolTipText(msg(cause(e)));assetHint.setText("Check folder and build system");}
            }
        }.execute();
    }
    private void doctor(){
        String path=sdk.getText().strip();doctorInfo.setText("Checking paths…");
        new SwingWorker<String,Void>(){
            protected String doInBackground()throws Exception{return Main.doctor(sdkPath(path));}
            protected void done(){try{doctorInfo.setText(get());}catch(Exception ex){doctorInfo.setText(msg(cause(ex)));}}
        }.execute();
    }
    private void choose(JTextField destination,String type){
        JFileChooser dialog=new JFileChooser();
        String current=destination.getText().strip();
        if(!current.isEmpty()){File f=new File(current);dialog.setCurrentDirectory(f.isDirectory()?f:f.getParentFile());}
        if(type.equals("dir"))dialog.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        else dialog.setFileFilter(new FileNameExtensionFilter(type.equals("apk")?"Android APK":type.equals("key")?"External content key":"James signing profile",type));
        if(dialog.showOpenDialog(this)==JFileChooser.APPROVE_OPTION){
            String selected=dialog.getSelectedFile().getAbsolutePath();
            if(destination==profile&&!selected.equals(profile.getText())){pass.setText("");access.setText("");inspectTimer.restart();}
            destination.setText(selected);
            if(destination==sdk)doctor();
        }
    }
    private Path saveAs(String title,String defaultName,boolean key){
        JFileChooser picker=new JFileChooser();picker.setDialogTitle(title);
        picker.setSelectedFile(new File(defaultName));
        if(picker.showSaveDialog(this)!=JFileChooser.APPROVE_OPTION)return null;
        Path selection=picker.getSelectedFile().toPath().toAbsolutePath().normalize();
        if(key&&!selection.toString().toLowerCase(Locale.ROOT).endsWith(".p12"))selection=Path.of(selection+".p12");
        return selection;
    }
    private void newSample(){
        if(busy)return;
        String[] options={"James VM wallet (.jms)","Java","Java + C and C++","Kotlin","Jetpack Compose","C# for .NET Android"};
        JComboBox<String> choices=new JComboBox<>(options);height(choices,40);
        JPanel box=col(field("Sample project",choices),13,small("Creates source files in a new or empty folder."));box.setPreferredSize(new Dimension(380,84));
        if(JOptionPane.showConfirmDialog(this,box,"New sample",JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE)!=JOptionPane.OK_OPTION)return;
        String kind=choices.getSelectedIndex()==0?"jms":Blueprints.VALID.get(choices.getSelectedIndex()-1);
        Path root=saveAs("Create sample folder","James-"+kind,false);if(root==null)return;
        try{
            Blueprints.create(root,kind);
            backend.setSelectedIndex(0);allAssets.setSelected(false);requireAssets.setSelected(!kind.equals("jms"));
            if(kind.equals("jms")&&rules.mayDiscard()){
                Path source=root.resolve("app/src/main/jamesRules/Test.jrule");
                rules.loadText(source,RuleCompiler.readSource(source));
            }
            contentKey.setText("");destination.setText("");project.setText(root.toString());go(0);
        }catch(Exception ex){notice(msg(ex));}
    }
    private void advanced(){
        JTextField external=input("Leave blank to bundle an offline key");
        external.setText(contentKey.getText());
        JPanel fields=col(field("External content key",row(external,button("Browse",null,()->choose(external,"key")),8)),
            12,lines("The app must obtain this 32-byte key from your own trusted service<br>and call JamesAssets.unlock before any protected reads."),14,
            lines("Offline mode embeds a recoverable asset key so the app can open<br>without a server. The signing password is never embedded."),13,
            lines("Automatic asset protection applies to Java and Kotlin app code.<br>All backends support the separate jamesAssets folder."));
        fields.setPreferredSize(new Dimension(470,235));
        if(JOptionPane.showConfirmDialog(this,fields,"Asset options",JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE)==JOptionPane.OK_OPTION)contentKey.setText(external.getText().trim());
    }
    private void createKey(){
        if(busy)return;
        Path target=saveAs("Save signing profile outside the source folder","James-release.p12",true);
        if(target==null)return;
        try{
            if(!project.getText().isBlank()&&target.startsWith(absolute(project.getText().trim()))){
                notice("Choose a location outside the source project. Private keys must stay out of build inputs.");return;
            }
            if(Files.exists(target)){notice("This file already exists. Choose a different name or open the existing profile.");return;}
        }catch(Exception ex){notice(msg(ex));return;}
        char[] password=Identity.generatePassword();
        start("Creating signing profile",false,()->Identity.create(target,password,runner),id->{
            applyProfile(id,password);
            JTextField pw=input("");pw.setFont(mono(15));pw.setText(new String(password));pw.setEditable(false);
            JTextField hash=input("");hash.setFont(mono(13));hash.setText(id.hash());hash.setEditable(false);
            JCheckBox saved=toggle("I saved the password and will back up the .p12 file.");
            JPanel panel=col(text("Save this password now",21,FG,true),8,
                small("The compiler will not display it again. Keep it separate from your key file."),18,
                field("Generated password",row(pw,button("Copy","copy",()->copy(pw.getText())),7)),14,
                field("Public access hash",row(hash,button("Copy","copy",()->copy(id.hash())),7)),15,saved);
            panel.setPreferredSize(new Dimension(625,267));
            do{
                JOptionPane.showMessageDialog(this,panel,"Signing profile created",JOptionPane.PLAIN_MESSAGE);
            }while(!saved.isSelected());
            pw.setText("");go(0);
        },()->Arrays.fill(password,'\0'));
    }
    private void applyProfile(Identity identity,char[] pwd){
        profile.setText(identity.file().toString());lookupKey.setText(profile.getText());
        access.setText(identity.hash());access.setCaretPosition(0);trusted.setText(identity.hash());
        pass.setText(new String(pwd));
    }
    private void readProfile(){
        if(busy)return;
        Path path;
        try{path=requiredPath(lookupKey,"Choose a signing profile.");}catch(Exception ex){notice(msg(ex));return;}
        char[] password=lookupPass.getPassword();lookupPass.setText("");
        if(password.length==0){notice("Enter the password to unlock the signing profile.");return;}
        start("Checking signing profile",false,()->Identity.unlock(path,password,"",""),id->{
            applyProfile(id,password);
            log("Access hash  "+id.hash());go(0);
        },()->Arrays.fill(password,'\0'));
    }
    private static Path requiredPath(JTextField f,String message)throws IOException{
        String text=f.getText().trim();check(!text.isEmpty(),message);return absolute(text);
    }
    private static Path optionalPath(JTextField f){return f.getText().isBlank()?null:absolute(f.getText().strip());}
    private Path chooseReleaseFolder(Path blocked,Path local,String reason)throws Exception{
        // Called on the build thread. The authenticated build can continue after a new choice.
        Path[] selection={null};
        SwingUtilities.invokeAndWait(()->{
            if(runner==null||runner.cancelled)return;
            JTextArea message=new JTextArea("James cannot write to the selected folder.\n"+blocked+"\n\n"+reason+
                "\n\nUse this release folder instead?\n"+local,8,46);
            message.setEditable(false);message.setLineWrap(true);message.setWrapStyleWord(true);
            message.setOpaque(false);message.setFont(font(14,false));message.setForeground(FG);message.setCaretPosition(0);
            Object[] choices={"Use suggested folder","Browse…","Cancel"};
            int pick=JOptionPane.showOptionDialog(this,message,"Choose a writable output folder",
                JOptionPane.DEFAULT_OPTION,JOptionPane.WARNING_MESSAGE,null,choices,choices[0]);
            if(pick==0)selection[0]=local;
            if(pick==1){
                JFileChooser dialog=new JFileChooser();
                dialog.setDialogTitle("Choose release folder");
                dialog.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                if(dialog.showOpenDialog(this)==JFileChooser.APPROVE_OPTION)
                    selection[0]=dialog.getSelectedFile().toPath().toAbsolutePath().normalize();
            }
            if(selection[0]!=null)destination.setText(selection[0].toString());
        });
        return selection[0];
    }
    private void compile(){
        if(busy)return;
        try{
            Path root=requiredPath(project,"Choose a project or start with New sample.");
            Project activeProject=new Project(root,selected(),allAssets.isSelected());
            if(rules.unsavedIn(activeProject)){
                go(4);
                notice("Save your edited rules before compiling this project. James builds from the files on disk.");
                return;
            }
            Path key=requiredPath(profile,"Select a signing key or create a new profile first.");
            String pin=activeProject.access(access.getText().strip());
            access.setText(pin);
            Engine.Request request=new Engine.Request(root,key,pin,"",sdkPath(sdk.getText().strip()),optionalPath(destination),selected(),
                allAssets.isSelected(),offline.isSelected(),optionalPath(contentKey),requireAssets.isSelected());
            char[] password=pass.getPassword();
            check(password.length>0,"Enter the signing password.");pass.setText("");
            start("Compiling release",true,()->new Engine(request,runner,this::chooseReleaseFolder).build(password),result->{
                apk.setText(result.apk().toString());trusted.setText(result.accessHash());
                lastResult=result.apk().getParent();openFolder.setEnabled(true);
                resultTitle.setText("Release verified");resultHint.setText(result.details().packageName()+"   /   "+result.details().assets()+" protected assets   /   "+result.details().rules()+" JMS rules");
                log("APK  "+result.apk());log("SHA-256  "+result.details().sha256());
            },()->Arrays.fill(password,'\0'));
        }catch(Exception ex){notice(msg(ex));}
    }
    private void verify(){
        if(busy)return;
        try{
            Path file=requiredPath(apk,"Choose a James APK.");String hash=fingerprint(trusted.getText());Path path=sdkPath(sdk.getText());
            start("Verifying release",true,()->new Sealer(new Sdk(path,0,""),runner).verify(file,hash),v->{
                resultTitle.setText("APK verified");resultHint.setText(v.packageName()+"   /   "+v.entries()+" signed files");
                log("Android v2 + v3 and ML-DSA-65 signatures passed.");
                log("Checked "+v.entries()+" signed files, including "+v.assets()+" encrypted assets.");
                log("JMS  /  "+v.modules()+" modules  /  "+v.rules()+" verified rules");
                log("APK SHA-256  "+v.sha256());log("Android certificate  "+v.certificate());log("ML-DSA-65 public key  "+v.quantum());
                lastResult=file.getParent();openFolder.setEnabled(true);
            },()->{});
        }catch(Exception ex){notice(msg(ex));}
    }

    private <T> void start(String description,boolean cancellable,Callable<T> action,Consumer<T> success,Runnable cleanup){
        busy=true;locked.forEach(b->b.setEnabled(false));cancel.setEnabled(cancellable);
        openFolder.setEnabled(false);lastResult=null;terminal.setText("");
        resultTitle.setText(description);resultTitle.setForeground(FG);resultHint.setText("Working…");
        progress.setValue(0);progress.setForeground(MINT);progress.setIndeterminate(true);
        runner=new Runner(this::log);
        go(3);log(description);
        new SwingWorker<T,Void>(){
            @Override protected T doInBackground()throws Exception{return action.call();}
            @Override protected void done(){
                try{
                    progress.setIndeterminate(false);progress.setValue(100);
                    cancel.setEnabled(false);T value=get();
                    resultTitle.setText("Complete");resultTitle.setForeground(MINT);
                    resultHint.setText("Finished successfully.");
                    success.accept(value);
                }catch(Exception ex){
                    Throwable error=cause(ex);
                    resultTitle.setText(runner.cancelled?"Build cancelled":"Task failed");resultTitle.setForeground(RED);
                    resultHint.setText("Review the details below and check your inputs.");
                    progress.setForeground(RED);log(msg(error));
                }finally{cleanup.run();busy=false;runner=null;locked.forEach(b->b.setEnabled(true));}
            }
        }.execute();
    }
    private static Throwable cause(Exception ex){return ex instanceof java.util.concurrent.ExecutionException && ex.getCause()!=null?ex.getCause():ex;}
    private void log(String message){
        Runnable append=()->{
            String stamp=LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            terminal.append("["+stamp+"]  "+message+System.lineSeparator());
            int size=terminal.getDocument().getLength();
            if(size>250000)terminal.replaceRange("",0,size-200000);
            terminal.setCaretPosition(terminal.getDocument().getLength());
        };
        if(SwingUtilities.isEventDispatchThread())append.run();else SwingUtilities.invokeLater(append);
    }
    private void cancelOperation(){
        if(runner!=null){runner.cancel();cancel.setEnabled(false);log("Cancelling build…");}
    }
    private void notice(String value){JOptionPane.showMessageDialog(this,value,"James Compiler",JOptionPane.INFORMATION_MESSAGE);}
    private void copy(String s){
        try{Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(s),null);}
        catch(IllegalStateException ex){notice("Clipboard is busy. Select the text to copy it manually.");}
    }
    private void openResult(){
        if(lastResult!=null)try{Desktop.getDesktop().open(lastResult.toFile());}catch(Exception ex){notice(msg(ex));}
    }
}
