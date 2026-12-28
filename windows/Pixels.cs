using System;
using System.IO;
using System.Linq;
using System.Text;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace ImageFoldPC {
internal static class Pixels {
    static readonly byte[] marker=Encoding.ASCII.GetBytes("ImageFold\0shuffle-v1");
    internal static uint Crc(byte[] bytes){
        uint v=0xffffffff;foreach(byte b in bytes){v^=b;for(int i=0;i<8;i++)v=(v>>1)^((v&1)==1?0xedb88320u:0u);}return ~v;
    }
    static byte[] Number(uint v){return new[]{(byte)(v>>24),(byte)(v>>16),(byte)(v>>8),(byte)v};}
    static readonly byte[] chunk=MakeChunk();
    static byte[] MakeChunk(){
        byte[] body=Encoding.ASCII.GetBytes("tEXt").Concat(marker).ToArray();
        return Number((uint)marker.Length).Concat(body).Concat(Number(Crc(body))).ToArray();
    }
    // ifMK: version followed by big-endian x,y,width,height records.
    static byte[] Tag(int[] boxes){
        if(boxes==null || boxes.Length==0)return chunk;
        byte[] body=Encoding.ASCII.GetBytes("ifMK").Concat(Number(1)).Concat(boxes.SelectMany(x=>Number((uint)x))).ToArray();
        return Number((uint)body.Length-4).Concat(body).Concat(Number(Crc(body))).ToArray();
    }
    static int Num(byte[] a,int i){return a[i]<<24|a[i+1]<<16|a[i+2]<<8|a[i+3];}
    static int[] Parse(Stream f){
        var r=new BinaryReader(f);var h=r.ReadBytes(41);
        if(h.Length!=41 || !h.Take(8).SequenceEqual(new byte[]{137,80,78,71,13,10,26,10}) || Num(h,8)!=13 || Num(h,12)!=0x49484452)return null;
        int n=Num(h,33);
        if(n==marker.Length && Num(h,37)==0x74455874 && r.ReadBytes(n+4).SequenceEqual(chunk.Skip(8)))return new int[0];
        if(Num(h,37)!=0x69664d4b || n<20 || n>516 || n%16!=4)return null;
        var data=r.ReadBytes(n+4);if(data.Length!=n+4 || Num(data,0)!=1)return null;
        var boxes=Enumerable.Range(1,n/4-1).Select(i=>Num(data,i*4)).ToArray();
        if(!Tag(boxes).Skip(8).SequenceEqual(data) || !Valid(boxes,Num(h,16),Num(h,20)))return null;
        return boxes;
    }
    internal static bool Marked(string path){using(var f=File.OpenRead(path))return Parse(f)!=null;}
    internal static bool Valid(int[] a,int w,int h){
        if(a.Length>128 || a.Length%4!=0 || w<=0 || h<=0 || (long)w*h>24000000)return false;
        long total=0;
        for(int i=0;i<a.Length;i+=4){
            int x=a[i],y=a[i+1],b=a[i+2],d=a[i+3];
            if(x<0||y<0||b<2||d<2||x>w-b||y>h-d)return false;
            total+=(long)b*d;
        }
        return total<=4L*w*h;
    }
    static void Apply(int[] src,int w,int[] boxes,bool restore){
        for(int k=0;k<boxes.Length;k+=4){
            int i=restore?boxes.Length-4-k:k,b=boxes[i+2],n=b*boxes[i+3],start=boxes[i+1]*w+boxes[i];
            int[] order=Order(n,1729),temp=new int[n];
            for(int j=0;j<n;j++)temp[j]=src[start+j/b*w+j%b];
            for(int j=0;j<n;j++){
                int at=restore?j:order[j];
                src[start+at/b*w+at%b]=temp[restore?order[j]:j];
            }
        }
    }
    sealed class JavaRandom {
        long seed;
        public JavaRandom(long s){seed=(s^25214903917L)&0xffffffffffffL;}
        int Next(){seed=unchecked(seed*25214903917L+11)&0xffffffffffffL;return (int)(seed>>17);}
        public int Bound(int n){
            int bits=Next();if((n & -n)==n)return (int)((n*(long)bits)>>31);
            int val=bits%n;while(unchecked(bits-val+n-1)<0){bits=Next();val=bits%n;}return val;
        }
    }
    static int[] Order(int n,int seed){
        var r=new JavaRandom(seed);var a=Enumerable.Range(0,n).ToArray();
        for(int i=n-1;i>0;i--){int j=r.Bound(i+1),tmp=a[j];a[j]=a[i];a[i]=tmp;}return a;
    }
    internal static BitmapSource Read(string path,bool shuffle,bool restore,int maxSide,int[] boxes=null){
        using(var stream=File.OpenRead(path)){
            if(shuffle && restore){
                boxes=Parse(stream);if(boxes==null)throw new InvalidDataException("图片缺少有效的还原标记");
                stream.Position=0;
            }
            var dec=BitmapDecoder.Create(stream,BitmapCreateOptions.PreservePixelFormat,BitmapCacheOption.OnDemand);
            BitmapSource b=dec.Frames[0];int w=b.PixelWidth,h=b.PixelHeight;
            if((long)w*h>24000000)throw new IOException("图片超过 2400 万像素");
            var input=new FormatConvertedBitmap(b,PixelFormats.Bgra32,null,0);
            var src=new int[w*h];input.CopyPixels(src,w*4,0);
            if(shuffle && boxes!=null && boxes.Length>0){
                if(!Valid(boxes,w,h))throw new IOException("蒙版范围无效");
                Apply(src,w,boxes,restore);shuffle=false;
            }
            double ratio=maxSide>0?Math.Min(1.0,(double)maxSide/Math.Max(w,h)):1;
            int tw=Math.Max(1,(int)(w*ratio)),th=Math.Max(1,(int)(h*ratio));
            var dst=new int[tw*th];
            int[] cx=shuffle?Order(w,721):null,cy=shuffle?Order(h,978):null;
            for(int y=0;y<th;y++){
                int sy=(int)((long)y*h/th),row=shuffle && restore?cy[sy]*w:sy*w;
                for(int x=0;x<tw;x++){
                    int sx=(int)((long)x*w/tw);
                    if(shuffle && !restore)dst[cy[y]*w+cx[x]]=src[y*w+x];
                    else dst[y*tw+x]=src[row+(shuffle?cx[sx]:sx)];
                }
            }
            var result=BitmapSource.Create(tw,th,96,96,PixelFormats.Bgra32,null,dst,tw*4);result.Freeze();return result;
        }
    }
    internal static string Store(string path,string dir,bool restore,int[] boxes=null){
        if(restore && !Marked(path))throw new InvalidDataException("缺少格式标记");
        BitmapSource pixels=Read(path,true,restore,0,boxes);var tag=Tag(boxes);
        Directory.CreateDirectory(dir);
        string id=Guid.NewGuid().ToString("N"),tmp=Path.Combine(dir,"."+id+".tmp"),dest=Path.Combine(dir,(restore?"还原-":"加密-")+id+".png");
        try{
            var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(pixels));
            using(var mem=new MemoryStream()){png.Save(mem);mem.Position=0;
                using(var output=File.Create(tmp)){
                    byte[] head=new byte[33];if(mem.Read(head,0,33)!=33)throw new IOException();
                    output.Write(head,0,33);if(!restore)output.Write(tag,0,tag.Length);
                    mem.CopyTo(output);output.Flush(true);
                }
            }
            File.Move(tmp,dest);return dest;
        }finally{if(File.Exists(tmp))File.Delete(tmp);}
    }
}
}