using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Windows.Forms;
using System.Reflection;
[assembly: AssemblyTitle("James Compiler")]
[assembly: AssemblyDescription("James Compiler for Android")]
[assembly: AssemblyProduct("James Compiler")]
[assembly: AssemblyCompany("James Compiler")]
[assembly: AssemblyVersion("1.1.0.0")]
[assembly: AssemblyFileVersion("1.1.0.0")]
internal static class Launcher {
    static string FindJava() {
        string home = Environment.GetEnvironmentVariable("JAVA_HOME");
        if (!String.IsNullOrEmpty(home) && File.Exists(Path.Combine(home,"bin","javac.exe")))return Path.Combine(home,"bin","javaw.exe");
        string java=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),"Java");
        if (Directory.Exists(java)) {
            foreach(string dir in Directory.EnumerateDirectories(java,"jdk-*").OrderByDescending(x=>x)){
                if (File.Exists(Path.Combine(dir,"bin","javac.exe")))return Path.Combine(dir,"bin","javaw.exe");
            }
        }
        foreach(string folder in (Environment.GetEnvironmentVariable("PATH")??"").Split(';')){
            try{
                string dir=folder.Trim().Trim('"');
                if (Path.IsPathRooted(dir) && File.Exists(Path.Combine(dir,"javac.exe")) && File.Exists(Path.Combine(dir,"javaw.exe")))return Path.Combine(dir,"javaw.exe");
            }catch(ArgumentException){}
        }
        throw new FileNotFoundException("A JDK is required. Install JDK 21 and set JAVA_HOME to its folder.");
    }
    [STAThread]
    static int Main() {
        try {
            string root=AppDomain.CurrentDomain.BaseDirectory;
            string jar=Path.Combine(root,"lib","james.jar");
            if (!File.Exists(jar))throw new FileNotFoundException("Keep James Compiler.exe and the lib folder together. Extract the full ZIP before opening the app.");
            ProcessStartInfo start=new ProcessStartInfo(FindJava(),"-Xmx1024m -Dfile.encoding=UTF-8 -jar \""+jar+"\" gui");
            start.UseShellExecute=false;start.WorkingDirectory=root;
            using (Process app=Process.Start(start)) {
                if (app.WaitForExit(2500) && app.ExitCode!=0)throw new Exception("Could not start James Compiler. Install JDK 21, then run james.cmd doctor in this directory.");
            }
            return 0;
        }catch(Exception ex){
            MessageBox.Show(ex.Message,"James Compiler",MessageBoxButtons.OK,MessageBoxIcon.Error);return 1;
        }
    }
}
