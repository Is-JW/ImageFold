using System;
using System.Collections.Generic;
using System.Collections.Specialized;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using Microsoft.VisualBasic.FileIO;
using Microsoft.Win32;
using Forms=System.Windows.Forms;

namespace ImageFoldPC {
public sealed class Row:INotifyPropertyChanged {
    public string Path{get;set;}
    BitmapSource bitmap;
    public BitmapSource Thumb {get{return bitmap;}set{bitmap=value;if(PropertyChanged!=null)PropertyChanged(this,new PropertyChangedEventArgs("Thumb"));}}
    public event PropertyChangedEventHandler PropertyChanged;
}
internal sealed partial class Gallery {
    internal readonly Window win;
    readonly ListBox list;
    readonly CheckBox mode;
    readonly string encoded,decoded,settings;
    bool plain,working,closed;
    int revision;
    List<Row> rows=new List<Row>();
    internal bool Restore {get{return mode.IsChecked==true;}}
    internal static Brush Brush(string hex){return (Brush)new BrushConverter().ConvertFromString(hex);}
    internal T Get<T>(string name) where T:class{return (T)win.FindName(name);}
    public Gallery(string[] args):this(args,Path.GetDirectoryName(typeof(Gallery).Assembly.Location),Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"ImageFoldPC")){}
    internal Gallery(string[] args,string libraryRoot,string preferences){
        using(var s=typeof(Gallery).Assembly.GetManifestResourceStream("Shell.xaml"))win=(Window)XamlReader.Load(s);
        encoded=Path.Combine(libraryRoot,"加密");decoded=Path.Combine(libraryRoot,"已解密");
        Directory.CreateDirectory(encoded);Directory.CreateDirectory(decoded);
        settings=preferences;
        Directory.CreateDirectory(settings);
        list=Get<ListBox>("Gallery");mode=Get<CheckBox>("Mode");mode.IsChecked=!File.Exists(Path.Combine(settings,"raw"));
        mode.Click+=(s,e)=>SetMode(mode.IsChecked==true);
        Click("Encrypted",()=>Switch(false));Click("Decoded",()=>Switch(true));
        Click("Mask",PickMask);Click("Import",Pick);Click("Folder",()=>Process.Start("explorer.exe","\""+(plain?decoded:encoded)+"\""));
        Click("WatchFolder",ChooseWatch);Click("StopWatch",StopMonitor);
        Click("View",OpenSelected);Click("Copy",Copy);
        Click("Save",()=>ConvertFiles(Selected(),true));Click("Delete",Remove);
        list.SelectionChanged+=(s,e)=>Controls();
        list.MouseDoubleClick+=(s,e)=>{if(ItemsControl.ContainerFromElement(list,e.OriginalSource as DependencyObject)!=null)OpenSelected();};
        list.KeyDown+=(s,e)=>{if(e.Key==Key.Enter){OpenSelected();e.Handled=true;}if(e.Key==Key.Delete)Remove();
            if(e.Key==Key.C && Keyboard.Modifiers==ModifierKeys.Control){Copy();e.Handled=true;}};
        win.DragOver+=(s,e)=>{e.Effects=e.Data.GetDataPresent(DataFormats.FileDrop)?DragDropEffects.Copy:DragDropEffects.None;e.Handled=true;};
        win.Drop+=(s,e)=>{var f=e.Data.GetData(DataFormats.FileDrop) as string[];if(f!=null)ConvertFiles(f,false);};
        win.Closing+=(s,e)=>{if(working){e.Cancel=true;Say("正在处理图片，完成后即可关闭");}};
        win.Closed+=(s,e)=>{closed=true;revision++;timer.Stop();if(bubble!=null)bubble.Close();};
        win.Loaded+=(s,e)=>{Switch(false);InitMonitor();if(args.Length>0)ConvertFiles(args,false);};
    }
    void Click(string name,Action action){Get<Button>(name).Click+=(s,e)=>action();}
    internal void Say(string msg){Get<TextBlock>("Status").Text=msg;}
    internal void SetMode(bool value){
        mode.IsChecked=value;
        string f=Path.Combine(settings,"raw");if(value){if(File.Exists(f))File.Delete(f);}else File.WriteAllText(f,"1");
        if(!plain)Reload();
    }
    void Switch(bool decodedTab){
        plain=decodedTab;Get<TextBlock>("Title").Text=plain?"已解密":"加密";
        Get<StackPanel>("ModePanel").Visibility=plain?Visibility.Collapsed:Visibility.Visible;
        Get<Button>("Encrypted").Background=Brush(plain?"#48414E":"#E2D1F5");
        Get<Button>("Decoded").Background=Brush(plain?"#E2D1F5":"#48414E");
        Get<Button>("Encrypted").Foreground=Brush(plain?"#FFFFFF":"#342B40");
        Get<Button>("Decoded").Foreground=Brush(plain?"#342B40":"#FFFFFF");Reload();
    }
    async void Reload(){
        int req=++revision;bool restore=!plain && Restore;
        string dir=plain?decoded:encoded;var chosen=new HashSet<string>(Selected(),StringComparer.OrdinalIgnoreCase);
        try{
            var found=await Task.Run(()=>Directory.EnumerateFiles(dir,"*.png").OrderByDescending(File.GetLastWriteTimeUtc)
                .Select(f=>new Row{Path=f}).ToList());
            if(req!=revision||closed)return;
            rows=found;list.ItemsSource=found;foreach(var r in found)if(chosen.Contains(r.Path))list.SelectedItems.Add(r);
            Get<TextBlock>("Empty").Text=found.Count==0?(plain?"在预览中点「保存到已解密」，图片就会出现在这里。":"拖入图片可全图加密，或选择「局部蒙版」。"):"";
            Controls();
            foreach(var item in found){
                if(req!=revision||closed)break;
                try{item.Thumb=await Task.Run(()=>Pixels.Read(item.Path,restore,restore,180));}catch(IOException){}catch(InvalidDataException){}catch(NotSupportedException){}catch(FileFormatException){}
            }
        }catch(Exception ex){if(req==revision)Say(ex.Message);}
    }
    string[] Selected(){return list.SelectedItems.Cast<Row>().Select(r=>r.Path).ToArray();}
    void Controls(){
        int n=list.SelectedItems.Count;Get<TextBlock>("Count").Text=n>0?"已选 "+n+" 张  /  "+rows.Count+" 张":rows.Count+" 张图片";
        Get<StackPanel>("Actions").Visibility=n>0?Visibility.Visible:Visibility.Collapsed;
        Get<Button>("Save").Visibility=plain?Visibility.Collapsed:Visibility.Visible;
        Get<Button>("View").IsEnabled=n==1;
    }
    void Pick(){
        var d=new OpenFileDialog{Filter="图片|*.png;*.jpg;*.jpeg;*.bmp;*.gif;*.tif;*.tiff",Multiselect=true};
        if(d.ShowDialog(win)==true)ConvertFiles(d.FileNames,false);
    }
    internal async void ConvertFiles(string[] files,bool restore){
        if(working){Say("当前批次完成后可继续添加");return;}
        if(files.Length==0)return;working=true;int done=0;string error="";
        foreach(string path in files.Distinct(StringComparer.OrdinalIgnoreCase)){
            try{Say("正在处理 "+(done+1)+" / "+files.Length);
                await Task.Run(()=>{
                    if(!restore && Pixels.Marked(path)){
                        if(!String.Equals(Path.GetDirectoryName(Path.GetFullPath(path)),encoded,StringComparison.OrdinalIgnoreCase)){
                            string dest=Path.Combine(encoded,"导入-"+Guid.NewGuid().ToString("N")+".png");
                            string tmp=dest+".tmp";try{File.Copy(path,tmp);File.Move(tmp,dest);}finally{if(File.Exists(tmp))File.Delete(tmp);}
                        }
                    }else Pixels.Store(path,restore?decoded:encoded,restore);
                });done++;
            }catch(Exception e){error=e.Message;}
        }
        working=false;Say("已处理 "+done+" / "+files.Length+" 张"+(error==""?"":" · "+error));
        if(!restore)Switch(false);else Reload();
    }
    void OpenSelected(){
        var item=list.SelectedItem as Row;if(item==null)return;
        ShowViewer(rows.Select(r=>r.Path).ToArray(),item.Path,!plain);
    }
    void ShowViewer(string[] files,string start,bool encrypted){
        var viewer=new Viewer(this,files,start,encrypted);
        viewer.ShowDialog();
        Row last=rows.FirstOrDefault(r=>r.Path==viewer.Current);
        if(last!=null){list.SelectedItem=last;list.ScrollIntoView(last);}
    }
    internal async Task SaveOne(string file){await Task.Run(()=>Pixels.Store(file,decoded,true));}
    void Copy(){
        var paths=new StringCollection();paths.AddRange(Selected());if(paths.Count==0)return;
        try{Clipboard.SetFileDropList(paths);Say("已复制 "+paths.Count+" 个文件，可粘贴到聊天窗口或文件夹");}
        catch(Exception ex){Say(ex.Message);}
    }
    void Remove(){
        var chosen=Selected();if(chosen.Length==0||working)return;
        if(MessageBox.Show(win,"将选中的 "+chosen.Length+" 张图片移到回收站？","图片还原",MessageBoxButton.OKCancel)!=MessageBoxResult.OK)return;
        try{foreach(string f in chosen)FileSystem.DeleteFile(f,UIOption.OnlyErrorDialogs,RecycleOption.SendToRecycleBin);Say("已移到回收站");}
        catch(Exception e){Say(e.Message);}Reload();
    }
    [STAThread] public static void Main(string[] args){
        try{var app=new Application();app.ShutdownMode=ShutdownMode.OnMainWindowClose;var g=new Gallery(args);app.Run(g.win);}
        catch(Exception e){MessageBox.Show(e.Message,"图片还原");}
    }
}
}



