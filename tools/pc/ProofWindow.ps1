# Windows PowerShell 5.1. A visible local test fixture. It only observes input and draws feedback.
param([Parameter(Mandatory=$true)][int]$Tag,[Parameter(Mandatory=$true)][string]$OutputFolder)
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Windows.Forms,System.Drawing
Add-Type -ReferencedAssemblies System.Windows.Forms,System.Drawing -TypeDefinition @'
using System;
using System.IO;
using System.Drawing;
using System.Windows.Forms;
using System.Runtime.InteropServices;
using System.Diagnostics;

public sealed class SanzTarget : Form
{
    [DllImport("user32.dll")] static extern IntPtr SetThreadDpiAwarenessContext(IntPtr v);
    [DllImport("user32.dll")] static extern bool ShowWindow(IntPtr h, int command);
    [DllImport("kernel32.dll")] static extern uint WTSGetActiveConsoleSessionId();
    static readonly int[] start={1,2,1,1,2,2,1,2};
    readonly Button[] buttons=new Button[3];
    readonly Label example=new Label();
    readonly TextBox answer=new TextBox();
    readonly Random random=new Random();
    readonly int[] order={0,1,2};
    readonly string dir;
    readonly int id;
    readonly Timer timer=new Timer();
    readonly Stopwatch elapsed=Stopwatch.StartNew();
    readonly Font heading=new Font("Segoe UI",23,FontStyle.Bold,GraphicsUnit.Pixel);
    readonly Font detail=new Font("Segoe UI",16,FontStyle.Regular,GraphicsUnit.Pixel);
    int stage, count, keys;
    string expected="";
    bool waiting, finished;

    public static void Start(int id, string dir) {
        SetThreadDpiAwarenessContext((IntPtr)(-4));
        Application.Run(new SanzTarget(id,dir));
    }
    string PathFor(string name){return Path.Combine(dir,name+"-"+id+".txt");}
    void Record(string s){
        File.AppendAllText(PathFor("results"),elapsed.ElapsedMilliseconds+" "+s+Environment.NewLine);
    }
    bool ConsoleActive(){return WTSGetActiveConsoleSessionId()==Process.GetCurrentProcess().SessionId;}
    SanzTarget(int tag, string directory){
        id=tag;dir=directory;
        Text="SANZ   /   Gemma visual input test";
        TopMost=true; AutoScaleMode=AutoScaleMode.None; DoubleBuffered=true;
        MaximizeBox=false;MinimizeBox=false;FormBorderStyle=FormBorderStyle.FixedDialog;
        StartPosition=FormStartPosition.Manual;ClientSize=new Size(860,334);
        Rectangle r=Screen.PrimaryScreen.WorkingArea;
        Location=new Point(r.Left+42,r.Bottom-Height-45);
        BackColor=Color.FromArgb(15,26,49);
        for(int i=2;i>0;i--){int j=random.Next(i+1);int t=order[i];order[i]=order[j];order[j]=t;}
        for(int i=0;i<3;i++){
            int index=i;
            Button b=buttons[i]=new Button();
            b.Bounds=new Rectangle(26+i*278,135,250,116);
            b.Font=new Font("Segoe UI",52,FontStyle.Bold,GraphicsUnit.Pixel);
            b.BackColor=Color.White;b.ForeColor=Color.FromArgb(14,34,74);
            b.FlatStyle=FlatStyle.Flat;b.TabStop=false;
            b.FlatAppearance.MouseOverBackColor=Color.White;
            b.MouseClick+=delegate(object sender,MouseEventArgs e){Clicked(index,e);};
            Controls.Add(b);
        }
        example.Bounds=new Rectangle(26,135,375,116);
        example.TextAlign=ContentAlignment.MiddleCenter;
        example.BackColor=Color.White; example.ForeColor=Color.Black;
        example.Font=new Font("Consolas",82,FontStyle.Bold,GraphicsUnit.Pixel);
        answer.Font=new Font("Consolas",66,FontStyle.Bold,GraphicsUnit.Pixel);
        answer.TextAlign=HorizontalAlignment.Center;answer.Multiline=false;
        answer.Bounds=new Rectangle(467,149,355,92);answer.MaxLength=4;
        answer.ImeMode=ImeMode.Disable;answer.ShortcutsEnabled=false;
        answer.KeyDown+=delegate(object sender,KeyEventArgs e){
            if(!waiting || finished)return;
            keys++;Record("KEY round="+(count+1)+" key="+e.KeyCode+" focused="+answer.Focused);
        };
        answer.TextChanged+=delegate{
            if(!waiting||finished||answer.Text.Length!=4)return;
            bool ok=ConsoleActive() && answer.Focused && answer.Text==expected && keys==4;
            Record("TEXT round="+(count+1)+" value="+answer.Text+" keys="+keys+" pass="+ok);
            waiting=false;
            BeginInvoke(new Action(delegate{if(!ok)Finish(false);else if(++count==3)Finish(true);else Round();}));
        };
        answer.GotFocus+=delegate{Invalidate();};answer.LostFocus+=delegate{Invalidate();};
        Controls.Add(example);Controls.Add(answer);
        Shown+=delegate{
            ShowWindow(Handle,4);
            Point p=PointToScreen(Point.Empty);Rectangle v=SystemInformation.VirtualScreen;
            File.WriteAllText(PathFor("geometry"),(p.X-v.X)+" "+(p.Y-v.Y)+" "+v.Width+" "+v.Height);
            Record("CONSOLE active="+ConsoleActive()+" x="+p.X+" y="+p.Y);
            Round();
        };
        timer.Interval=250;
        timer.Tick+=delegate{if(File.Exists(PathFor("end")) || elapsed.ElapsedMilliseconds>900000)Close();};
        timer.Start();
    }
    void Round(){
        stage=count*2;keys=0;answer.Visible=example.Visible=false;
        answer.Text="";
        for(int i=0;i<3;i++){
            buttons[i].Text=i==order[count]?"SUN":i==(order[count]+1)%3?"CAT":"BUS";
            buttons[i].Visible=true;
        }
        Record("CHOICES round="+(count+1)+" labels="+buttons[0].Text+","+buttons[1].Text+","+buttons[2].Text);
        Refresh();
    }
    void Clicked(int i,MouseEventArgs e){
        if(waiting||finished||e.Button!=MouseButtons.Left)return;
        Point p=Cursor.Position;
        bool ok=ConsoleActive() && i==order[count] && Math.Abs(e.X-125)<=6 && Math.Abs(e.Y-58)<=6;
        Record("CLICK round="+(count+1)+" index="+(i+1)+" label="+buttons[i].Text+" cursor="+p.X+","+p.Y+" pass="+ok);
        if(!ok){Finish(false);return;}
        foreach(Button b in buttons)b.Visible=false;
        expected=random.Next(1000,10000).ToString();
        Record("SAMPLE round="+(count+1)+" digits="+expected);
        example.Text=expected;stage++;waiting=true;
        example.Visible=answer.Visible=true;answer.Focus();Refresh();
    }
    void Finish(bool ok){
        finished=true;stage=ok?6:7;
        foreach(Button b in buttons)b.Visible=false;
        example.Visible=answer.Visible=false;
        Record("END rounds="+count+" pass="+ok);
        Refresh();
    }
    protected override void OnPaint(PaintEventArgs e){
        base.OnPaint(e);
        Graphics g=e.Graphics;
        int s=waiting&&!answer.Focused?8:stage;
        int data=id|(s<<16);
        for(int i=0;i<28;i++){
            Brush color=i<8?(start[i]==1?Brushes.Magenta:Brushes.Cyan):
                ((data&(1<<(i-8)))!=0?Brushes.White:Brushes.Black);
            g.FillRectangle(color,22+16*i,16,16,16);
        }
        g.DrawString("SANZ    /    GEMMA ON DEVICE",detail,Brushes.Turquoise,550,14);
        string title=finished?(stage==6?"Verified     3 / 3":"Stopped"):waiting?"Copy the four digits to the empty box":"Choose SUN";
        g.DrawString(title,heading,Brushes.White,25,59);
        g.DrawString("Round   "+Math.Min(3,count+1)+" / 3",heading,Brushes.LightSkyBlue,677,59);
        if(finished)g.DrawString(stage==6?"All mouse and keyboard events received":"No further input expected",heading,Brushes.White,26,159);
        g.DrawString("Windows Remote Assistance     /     Close this window to end the test.",detail,Brushes.LightSteelBlue,26,287);
    }
}
'@
[SanzTarget]::Start($Tag,$OutputFolder)
