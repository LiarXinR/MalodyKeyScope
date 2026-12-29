package app.keyscope.rhythm;
import java.util.*;
public class PreviewFeaturesTest {
 static void put(StringBuilder b,int x){b.append((char)x).append((char)(x>>>16));}
 static String packet(int left,int right,int size,List<int[]> data){
  StringBuilder b=new StringBuilder("K");
  for(int v:new int[]{left,right,size,0,0})put(b,v);
  for(int[] h:data)if(h[0]>=left&&h[0]<right)for(int v:h)put(b,v);
  return b.toString();
 }
 static void checkHands(int n){
  LaneAcc meter=new LaneAcc(n);
  List<int[]> hits=new ArrayList<>();
  int all=0;
  for(int lane=0;lane<n;lane++){
   for(int j=0;j<=lane;j++){
    int grade=j==0?1:2;
    hits.add(new int[]{lane,j,0,lane,0,grade});
    all++;
   }
  }
  assert meter.accept(packet(0,n,n,hits));
  for(int mode=0;mode<3;mode++){
   LaneAcc.Stats s=meter.stats(mode);
   int mid=n/2, left=mid+(n%2==1&&mode==1?1:0),right=mid+(n%2==1&&mode==2?1:0);
   int lc=left*(left+1)/2,rc=right*(2*n-right+1)/2;
   assert s.separateMiddle==(n%2==1&&mode==0);
   if(s.separateMiddle){
    assert s.acc[mid]==Math.round(10000.*mid/(mid+1));
    assert s.leftMiss+s.miss[mid]+s.rightMiss==n;
   }
   assert s.acc.length==n&&s.leftMiss==left&&s.rightMiss==right;
   assert s.left==Math.round(10000.*(lc-left)/lc);
   assert s.right==Math.round(10000.*(rc-right)/rc);
   assert lc+rc==all-(n%2==1&&mode==0?mid+1:0);
   for(int i=0;i<n;i++)assert s.miss[i]==1&&s.height(i)>=0&&s.height(i)<=1;
   assert meter.accept(packet(meter.start(),n,n,hits));
   assert meter.stats(mode).same(s);
  }
  hits.get(hits.size()-n)[5]=2;
  assert meter.accept(packet(meter.start(),n,n,hits));
  assert meter.stats(0).miss[n-1]==0;
  meter.reset();assert meter.stats(0).left==-1&&meter.stats(0).right==-1;
 }
 public static void main(String[]args)throws Exception{
  assert !LaneAcc.supported(3)&&!LaneAcc.supported(19);
  for(int n=4;n<=18;n++)checkHands(n);
  LaneAcc.Stats scale=new LaneAcc.Stats(new int[]{800,790,100,0},new int[]{8,8,1,0},new int[4],0);
  assert scale.high==10000&&scale.low==9775&&scale.height(0)>scale.height(1);
  assert scale.acc[3]==-1;
  System.out.println("PASS 4K-18K, odd middle routing, weighted hands, misses, scale and no data");
  TreeMap<Double,Double> red=new TreeMap<>(),green=new TreeMap<>();
  red.put(0.,120.);red.put(1500.,180.);green.put(500.,-50.);green.put(1000.,-200.);
  ScrollTrack a=ScrollTrack.mania(red,green,120.);
  assert a.distance(2000)==2500;
  assert a.distance(500)==500;
  assert a.distance(1200)==1600;
  green.clear();green.put(0.,1.);green.put(400.,0.);green.put(500.,-1.);green.put(800.,2.);
  ScrollTrack b=new ScrollTrack(green);
  assert b.distance(-100)==-100&&b.distance(475)==400&&b.distance(900)==300;
  assert b.extreme(200,900,true)==400&&b.extreme(200,900,false)==100;
  System.out.println("PASS SV/stop/reverse/BPM/seek");
  LaneAcc meter=new LaneAcc();
  List<int[]> hits=Arrays.asList(new int[]{0,0,0,0,0,2},new int[]{1,0,0,1,0,4},new int[]{2,0,0,2,0,8},new int[]{3,0,0,3,0,1});
  assert !meter.accept(packet(0,2,4,hits));
  assert meter.accept(packet(1,4,4,hits));
  assert Arrays.equals(meter.snapshot(),new int[]{10000,7500,4000,0});
  assert !meter.accept(packet(0,1,1,hits))&&meter.total()==0;
  assert meter.accept(packet(0,1,1,hits))&&meter.total()==1;
  assert !meter.accept("!records")&&meter.total()==0;
  assert meter.accept(packet(0,1,1,hits));
  hits.get(0)[5]=4;
  assert meter.accept(packet(0,1,1,hits))&&meter.total()==1;
  assert Arrays.equals(meter.snapshot(),new int[]{7500,-1,-1,-1});
  assert meter.accept(packet(0,4,4,hits))&&meter.total()==4;
  assert !meter.accept(packet(2,4,4,hits))&&meter.total()==0;
  System.out.println("PASS lane grades, overlapping rows, reset and gaps");
 }
}
