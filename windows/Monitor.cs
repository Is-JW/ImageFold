using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using Forms=System.Windows.Forms;

namespace ImageFoldPC {
internal sealed partial class Gallery {
    readonly DispatcherTimer timer=new DispatcherTimer{Interval=TimeSpan.FromSeconds(1)};
    string watched;
    readonly Dictionary<string,long> seen=new Dictionary<string,long>(StringComparer.OrdinalIgnoreCase);
    readonly Dictionary<string,long> waiting=new Dictionary<string,long>(StringComparer.OrdinalIgnoreCase);
    readonly List<string> received=new List<string>();
    bool checking,opened;
    Window bubble;Image thumb;TextBlock badge;
    void InitMonitor(){
        timer.Tick+=async(s,e)=>await Tick();
        string pref=Path.Combine(settings,"monitor.txt");
        if(File.Exists(pref)){
            string d=File.ReadAllText(pref);if(Directory.Exists(d)){StartMonitor(d);return;}
        }MonitorLabel();
    }
    void MonitorLabel(){
        Get<TextBlock>("WatchState").Text=watched==null?"收图监看已关闭":"正在监看 · "+Path.GetFileName(watched);
        Get<TextBlock>("WatchState").ToolTip=watched;
        Get<Button>("StopWatch").Visibility=watched==null?Visibility.Collapsed:Visibility.Visible;
    }
    void ChooseWatch(){
        using(var dlg=new Forms.FolderBrowserDialog{Description="选择 QQ 保存图片的目录。开始后，新保存的带标记 PNG 将自动移入「加密」。"}){
            if(dlg.ShowDialog()==Forms.DialogResult.OK)StartMonitor(dlg.SelectedPath);
        }
    }
    static long Stamp(FileInfo f){return f.LastWriteTimeUtc.Ticks^f.Length;}
    static Dictionary<string,long> Scan(string dir){
        var entries=new Dictionary<string,long>(StringComparer.OrdinalIgnoreCase);
        foreach(var file in new DirectoryInfo(dir).EnumerateFiles("*.png")){
            try{entries[file.FullName]=Stamp(file);}catch(IOException){}
        }return entries;
    }
    void StartMonitor(string folder){
        string d=Path.GetFullPath(folder).TrimEnd(Path.DirectorySeparatorChar);
        if(String.Equals(d,encoded,StringComparison.OrdinalIgnoreCase)||String.Equals(d,decoded,StringComparison.OrdinalIgnoreCase)){
            Say("请选择聊天图片的保存目录");return;
        }
        try{var baseline=Scan(folder);seen.Clear();foreach(var pair in baseline)seen[pair.Key]=pair.Value;
            waiting.Clear();watched=folder;File.WriteAllText(Path.Combine(settings,"monitor.txt"),folder);
            timer.Start();MonitorLabel();Say("仅监看此目录中新保存的带标记 PNG");
        }catch(Exception e){Say(e.Message);}
    }
    void StopMonitor(){timer.Stop();watched=null;File.Delete(Path.Combine(settings,"monitor.txt"));MonitorLabel();}
    async Task Tick(){
        if(checking||watched==null)return;checking=true;string dir=watched;
        try{
            var current=await Task.Run(()=>Scan(dir));if(dir!=watched||closed)return;
            foreach(var gone in seen.Keys.Except(current.Keys,StringComparer.OrdinalIgnoreCase).ToArray())seen.Remove(gone);
            foreach(var gone in waiting.Keys.Except(current.Keys,StringComparer.OrdinalIgnoreCase).ToArray())waiting.Remove(gone);
            var fresh=new List<string>();
            foreach(var pair in current){
                long previous;if(seen.TryGetValue(pair.Key,out previous)&&previous==pair.Value)continue;
                if(!waiting.TryGetValue(pair.Key,out previous)||previous!=pair.Value){waiting[pair.Key]=pair.Value;continue;}
                string path=pair.Key;
                try{
                    if(!Pixels.Marked(path)){seen[path]=pair.Value;waiting.Remove(path);continue;}
                    var image=await Task.Run(()=>Pixels.Read(path,true,true,220));
                    if(dir!=watched||closed)return;
                    string dest=MoveReceipt(path,encoded,pair.Value);
                    if(dest==null)continue;
                    waiting.Remove(path);fresh.Add(dest);
                    if(opened){received.Clear();opened=false;}received.Add(dest);ShowReceipt(image);
                }catch(IOException){}catch(UnauthorizedAccessException){Say("无法移动图片，请确认来源目录允许修改");}
                catch(Exception){seen[path]=pair.Value;Say("部分带标记图片无法读取");}
            }
            if(fresh.Count>0){Say("收到 "+fresh.Count+" 张图片");if(!plain)Reload();}
        }catch(Exception e){Say(e.Message);}finally{checking=false;}
    }
    internal static string MoveReceipt(string path,string directory,long expected){
        using(File.Open(path,FileMode.Open,FileAccess.Read,FileShare.None)){}
        if(Stamp(new FileInfo(path))!=expected)return null;
        string destination=Path.Combine(directory,"收图-"+Guid.NewGuid().ToString("N")+".png");
        File.Move(path,destination);return destination;
    }
    void ShowReceipt(System.Windows.Media.Imaging.BitmapSource image){
        if(bubble==null){
            bubble=new Window{Width=172,Height=156,WindowStyle=WindowStyle.None,ResizeMode=ResizeMode.NoResize,
                ShowInTaskbar=false,ShowActivated=false,Topmost=true,Background=Brush("#28232E"),FontFamily=win.FontFamily};
            var p=new DockPanel{Margin=new Thickness(8)};
            badge=new TextBlock{Foreground=Brush("#E0D2F5"),Margin=new Thickness(2,0,0,5)};
            var top=new DockPanel();DockPanel.SetDock(top,Dock.Top);p.Children.Add(top);
            var close=new Button{Content="×",Width=23,Height=22};DockPanel.SetDock(close,Dock.Right);top.Children.Add(close);
            close.Click+=(s,e)=>bubble.Hide();top.Children.Add(badge);
            badge.MouseLeftButtonDown+=(s,e)=>bubble.DragMove();
            thumb=new Image{Stretch=Stretch.Uniform};p.Children.Add(thumb);bubble.Content=p;
            thumb.Cursor=Cursors.Hand;thumb.MouseLeftButtonUp+=(s,e)=>{
                bubble.Hide();opened=true;var files=received.AsEnumerable().Reverse().ToArray();
                if(files.Length>0)ShowViewer(files,files[0],true);
            };
            bubble.Left=SystemParameters.WorkArea.Right-188;bubble.Top=SystemParameters.WorkArea.Bottom-175;
            bubble.Closed+=(s,e)=>bubble=null;
        }
        badge.Text="本次收到 "+received.Count+" 张";thumb.Source=image;bubble.Show();
    }
}
}