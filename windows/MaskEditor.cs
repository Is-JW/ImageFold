using System;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Threading.Tasks;
using System.Collections.Generic;
using Rectangle=System.Windows.Shapes.Rectangle;

namespace ImageFoldPC {
internal sealed class MaskEditor:Window {
    readonly List<int> boxes=new List<int>();
    readonly Canvas layer=new Canvas{Background=Brushes.Transparent,Cursor=Cursors.Cross,ClipToBounds=true};
    readonly TextBlock hint=new TextBlock{VerticalAlignment=VerticalAlignment.Center};
    readonly Button undo=new Button{Content="撤销"},clear=new Button{Content="清空"},save=new Button{Content="保存蒙版图"};
    readonly BitmapSource source;
    Point start; Rectangle current;
    internal int[] Boxes {get{return boxes.ToArray();}}
    public MaskEditor(Window owner,BitmapSource frame){
        source=frame;Owner=owner;Resources=owner.Resources;FontFamily=owner.FontFamily;
        Title="局部蒙版";WindowStartupLocation=WindowStartupLocation.CenterOwner;
        Width=Math.Min(1040,SystemParameters.WorkArea.Width);Height=Math.Min(780,SystemParameters.WorkArea.Height);
        MinWidth=580;MinHeight=360;Background=Gallery.Brush("#1D1A22");Foreground=Brushes.White;
        var root=new DockPanel{Margin=new Thickness(18)};Content=root;
        var bar=new DockPanel{Margin=new Thickness(0,14,0,0)};DockPanel.SetDock(bar,Dock.Bottom);root.Children.Add(bar);
        save.Background=Gallery.Brush("#DFD2FF");
        foreach(var b in new[]{save,clear,undo}){DockPanel.SetDock(b,Dock.Right);bar.Children.Add(b);}
        bar.Children.Add(hint);
        var title=new TextBlock{Text="局部蒙版    /    拖动框选要混淆的部分，可连续框选多处",FontSize=16,Margin=new Thickness(0,0,0,14)};
        DockPanel.SetDock(title,Dock.Top);root.Children.Add(title);
        var host=new Grid();root.Children.Add(host);
        var surface=new Grid{HorizontalAlignment=HorizontalAlignment.Center,VerticalAlignment=VerticalAlignment.Center};
        host.Children.Add(surface);surface.Children.Add(new Image{Source=frame,Stretch=Stretch.Fill});surface.Children.Add(layer);
        host.SizeChanged+=(s,e)=>{
            double f=Math.Min(host.ActualWidth/frame.PixelWidth,host.ActualHeight/frame.PixelHeight);
            surface.Width=f*frame.PixelWidth;surface.Height=f*frame.PixelHeight;
        };
        layer.SizeChanged+=(s,e)=>Redraw();
        layer.MouseLeftButtonDown+=(s,e)=>{start=e.GetPosition(layer);layer.CaptureMouse();current=Shape(new Rect(start,start));};
        layer.MouseMove+=(s,e)=>{if(current!=null)Place(current,new Rect(start,Clamp(e.GetPosition(layer))));};
        layer.MouseLeftButtonUp+=(s,e)=>{
            if(current==null)return;
            var r=new Rect(start,Clamp(e.GetPosition(layer)));current=null;layer.ReleaseMouseCapture();
            double dx=frame.PixelWidth/layer.ActualWidth,dy=frame.PixelHeight/layer.ActualHeight;
            int x=Math.Max(0,(int)(r.Left*dx)),y=Math.Max(0,(int)(r.Top*dy));
            int w=Math.Min(frame.PixelWidth,(int)Math.Ceiling(r.Right*dx))-x,h=Math.Min(frame.PixelHeight,(int)Math.Ceiling(r.Bottom*dy))-y;
            var next=new[]{x,y,w,h};
            bool ok=r.Width>=3 && r.Height>=3 && Pixels.Valid(boxes.Concat(next).ToArray(),frame.PixelWidth,frame.PixelHeight);
            if(ok)boxes.AddRange(next);Redraw();if(!ok)hint.Text="选区太小或已达上限";
        };
        layer.LostMouseCapture+=(s,e)=>{if(current!=null)Redraw();};
        undo.Click+=(s,e)=>Undo();clear.Click+=(s,e)=>{boxes.Clear();Redraw();};
        save.Click+=(s,e)=>DialogResult=true;
        PreviewKeyDown+=(s,e)=>{if(e.Key==Key.Escape)Close();else if(e.Key==Key.Z && Keyboard.Modifiers==ModifierKeys.Control)Undo();};
        Redraw();
    }
    void Undo(){if(boxes.Count>0)boxes.RemoveRange(boxes.Count-4,4);Redraw();}
    Point Clamp(Point p){return new Point(Math.Max(0,Math.Min(layer.ActualWidth,p.X)),Math.Max(0,Math.Min(layer.ActualHeight,p.Y)));}
    static void Place(Rectangle a,Rect r){Canvas.SetLeft(a,r.X);Canvas.SetTop(a,r.Y);a.Width=r.Width;a.Height=r.Height;}
    Rectangle Shape(Rect r){
        var a=new Rectangle{Fill=Gallery.Brush("#886B47A8"),Stroke=Brushes.White,StrokeThickness=1.5,IsHitTestVisible=false};
        layer.Children.Add(a);Place(a,r);return a;
    }
    void Redraw(){
        current=null;layer.Children.Clear();
        double dx=layer.ActualWidth/source.PixelWidth,dy=layer.ActualHeight/source.PixelHeight;
        for(int i=0;i<boxes.Count;i+=4)Shape(new Rect(boxes[i]*dx,boxes[i+1]*dy,boxes[i+2]*dx,boxes[i+3]*dy));
        save.IsEnabled=undo.IsEnabled=clear.IsEnabled=boxes.Count>0;
        hint.Text="已选 "+boxes.Count/4+" 处   ·   原图保留";
    }
}
internal sealed partial class Gallery {
    async void PickMask(){
        if(working)return;
        var d=new Microsoft.Win32.OpenFileDialog{Filter="图片|*.png;*.jpg;*.jpeg;*.bmp;*.gif;*.tif;*.tiff"};
        if(d.ShowDialog(win)!=true)return;
        working=true;
        try{
            string path=d.FileName;
            if(Pixels.Marked(path)){Say("请先还原这张图，再添加蒙版");return;}
            Say("正在打开图片…");
            var frame=await Task.Run(()=>Pixels.Read(path,false,false,0));
            var editor=new MaskEditor(win,frame);
            if(editor.ShowDialog()!=true){Say("已取消");return;}
            int[] boxes=editor.Boxes;Say("正在保存蒙版图…");
            await Task.Run(()=>Pixels.Store(path,encoded,false,boxes));
            Switch(false);Say("已保存蒙版图 · 关闭解密预览可查看混淆效果");
        }catch(Exception e){Say(e.Message);}finally{working=false;}
    }
}
}
