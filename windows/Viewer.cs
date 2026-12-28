using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace ImageFoldPC {
internal sealed class Viewer:Window {
    readonly Gallery app;readonly string[] files;readonly bool encrypted;
    readonly Image photo=new Image{Stretch=Stretch.Fill};
    readonly ScrollViewer scroller=new ScrollViewer{HorizontalScrollBarVisibility=ScrollBarVisibility.Auto,VerticalScrollBarVisibility=ScrollBarVisibility.Auto};
    readonly TextBlock counter=new TextBlock(),status=new TextBlock();
    readonly CheckBox mode=new CheckBox{Content="解密预览",VerticalAlignment=VerticalAlignment.Center,Margin=new Thickness(12,0,18,0)};
    readonly Button save=new Button();readonly HashSet<string> saved=new HashSet<string>();
    int index,revision;double zoom=1;BitmapSource frame;bool busy;
    Point anchor;double startX,startY;
    public string Current{get{return files[index];}}
    public Viewer(Gallery app,string[] files,string current,bool encrypted){
        this.app=app;this.files=files;this.encrypted=encrypted;index=Math.Max(0,Array.IndexOf(files,current));
        Title="图片预览";Owner=app.win;WindowStartupLocation=WindowStartupLocation.CenterOwner;
        Width=Math.Min(1080,SystemParameters.WorkArea.Width);Height=Math.Min(800,SystemParameters.WorkArea.Height);
        MinWidth=520;MinHeight=350;Background=Gallery.Brush("#1D1A22");Foreground=Brushes.White;FontFamily=app.win.FontFamily;
        Resources=app.win.Resources;
        var root=new DockPanel{Margin=new Thickness(16)};Content=root;
        var top=new DockPanel();DockPanel.SetDock(top,Dock.Top);root.Children.Add(top);
        var back=Button("‹  返回",()=>Close());top.Children.Add(back);
        counter.HorizontalAlignment=HorizontalAlignment.Right;counter.VerticalAlignment=VerticalAlignment.Center;top.Children.Add(counter);
        var bar=new StackPanel{Orientation=Orientation.Horizontal,Margin=new Thickness(0,10,0,0)};
        DockPanel.SetDock(bar,Dock.Bottom);root.Children.Add(bar);
        bar.Children.Add(Button("‹",()=>Step(-1)));bar.Children.Add(Button("›",()=>Step(1)));
        mode.Foreground=Brushes.White;mode.IsChecked=app.Restore;mode.Visibility=encrypted?Visibility.Visible:Visibility.Collapsed;
        mode.Click+=(s,e)=>{app.SetMode(mode.IsChecked==true);Render();};bar.Children.Add(mode);
        save.Content="保存到已解密";save.Click+=async(s,e)=>{
            if(busy)return;busy=true;save.IsEnabled=false;
            try{await app.SaveOne(Current);saved.Add(Current);status.Text="已保存";}
            catch(Exception ex){status.Text=ex.Message;}finally{busy=false;UpdateSave();}
        };bar.Children.Add(save);status.Margin=new Thickness(10,0,0,0);status.VerticalAlignment=VerticalAlignment.Center;bar.Children.Add(status);
        var center=new Grid();center.Children.Add(photo);scroller.Content=center;root.Children.Add(scroller);
        scroller.SizeChanged+=(s,e)=>SizePhoto();
        photo.MouseLeftButtonDown+=(s,e)=>{if(e.ClickCount==2){Scale(zoom==1?2.5:1);return;}
            anchor=e.GetPosition(scroller);startX=scroller.HorizontalOffset;startY=scroller.VerticalOffset;photo.CaptureMouse();};
        photo.MouseMove+=(s,e)=>{if(photo.IsMouseCaptured){var pos=e.GetPosition(scroller);
            scroller.ScrollToHorizontalOffset(startX+anchor.X-pos.X);scroller.ScrollToVerticalOffset(startY+anchor.Y-pos.Y);}};
        photo.MouseLeftButtonUp+=(s,e)=>photo.ReleaseMouseCapture();
        scroller.PreviewMouseWheel+=(s,e)=>{Scale(Math.Max(1,Math.Min(8,zoom*(e.Delta>0?1.25:.8))));e.Handled=true;};
        PreviewKeyDown+=(s,e)=>{if(e.Key==Key.Left){Step(-1);e.Handled=true;}else if(e.Key==Key.Right){Step(1);e.Handled=true;}else if(e.Key==Key.Escape)Close();};
        Closing+=(s,e)=>{if(busy)e.Cancel=true;};Closed+=(s,e)=>revision++;Loaded+=(s,e)=>Render();
    }
    static Button Button(string label,Action action){var b=new Button{Content=label};b.Click+=(s,e)=>action();return b;}
    void Step(int delta){int n=index+delta;if(busy||n<0||n>=files.Length)return;index=n;Render();}
    void Scale(double v){zoom=v;SizePhoto();}
    void SizePhoto(){if(frame==null)return;
        double fit=Math.Min(Math.Max(30,scroller.ActualWidth-20)/frame.PixelWidth,Math.Max(30,scroller.ActualHeight-20)/frame.PixelHeight);
        photo.Width=frame.PixelWidth*fit*zoom;photo.Height=frame.PixelHeight*fit*zoom;
    }
    void UpdateSave(){save.Visibility=encrypted && mode.IsChecked==true?Visibility.Visible:Visibility.Collapsed;
        save.IsEnabled=frame!=null && !busy && !saved.Contains(Current);save.Content=saved.Contains(Current)?"已保存":"保存到已解密";}
    async void Render(){
        int req=++revision;string file=Current;bool restore=encrypted && mode.IsChecked==true;
        counter.Text=(index+1)+" / "+files.Length;frame=null;photo.Source=null;UpdateSave();status.Text="载入中…";
        try{var b=await Task.Run(()=>Pixels.Read(file,restore,restore,2560));
            if(req!=revision)return;frame=b;photo.Source=b;zoom=1;SizePhoto();status.Text="";UpdateSave();
        }catch(Exception e){if(req==revision)status.Text=e.Message;}
    }
}
}