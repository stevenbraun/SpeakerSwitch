package com.speakerswitch;
import android.app.*; import android.os.*; import android.bluetooth.*; import android.bluetooth.le.*; import android.content.pm.PackageManager; import android.view.*; import android.widget.*; import java.util.*;
public class MainActivity extends Activity {
 static final int SCREEN_COLOR=0xffadd8e6, STATUS_COLOR=0xff17324d;
 final Handler h=new Handler(Looper.getMainLooper());
 static final String ADDRESS_PREFS="relay_addresses", ROOM_ADDRESS="dsd_tech_address";
 private String rememberedRoomAddress="";
 private final Runnable scanDeadline=()->{if(this.scanning){stopScan();choose();}};
 final UUID service=UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb"), characteristic=UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb");
 BluetoothAdapter adapter; BluetoothGatt gatt; BluetoothGattCharacteristic ch; BluetoothLeScanner scanner; boolean scanning,busy,target,initializing,speakerWasConnected; Boolean last=null; int channel; TextView status; BorderedButton power; ConnectionButton connect; RelayPanel relayPanel; final LinkedHashMap<String,BluetoothDevice> devices=new LinkedHashMap<>();
 final Runnable timeout=()->fail("Bluetooth operation timed out; relay state unknown");
 @Override public void onCreate(Bundle b) {
  super.onCreate(b);
  adapter=getSystemService(BluetoothManager.class).getAdapter();
  StereoLayout screen=new StereoLayout();
  screen.setBackgroundColor(SCREEN_COLOR);
  screen.setPadding(dp(16),dp(12),dp(16),dp(12));
  FrameLayout title=new FrameLayout(this);
  TextView outline=new TextView(this){
   @Override protected void onDraw(android.graphics.Canvas canvas){
    android.text.TextPaint p=getPaint();
    android.graphics.Paint.Style prior=p.getStyle();
    float priorWidth=p.getStrokeWidth();
    android.graphics.Paint.Join priorJoin=p.getStrokeJoin();
    p.setStyle(android.graphics.Paint.Style.STROKE);
    p.setStrokeWidth(dp(3));
    p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
    super.onDraw(canvas);
    p.setStyle(prior);
    p.setStrokeWidth(priorWidth);
    p.setStrokeJoin(priorJoin);
   }
  };
  styleTitle(outline,0xffd00000);
  outline.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
  title.addView(outline,new FrameLayout.LayoutParams(-1,-2));
  TextView titleFill=new TextView(this);
  styleTitle(titleFill,0xffffffff);
  title.addView(titleFill,new FrameLayout.LayoutParams(-1,-2));
  screen.addView(title,new ViewGroup.LayoutParams(-1,-2));

  LinearLayout system=new LinearLayout(this);
  system.setOrientation(LinearLayout.VERTICAL);
  system.setGravity(Gravity.CENTER_HORIZONTAL);
  relayPanel=new RelayPanel(this,system);
  screen.addView(system,new ViewGroup.LayoutParams(-1,-2));

  LinearLayout rooms=new LinearLayout(this);
  rooms.setOrientation(LinearLayout.VERTICAL);
  rooms.setGravity(Gravity.CENTER_HORIZONTAL);
  status=new TextView(this);
  status.setTextColor(STATUS_COLOR);
  status.setGravity(Gravity.CENTER);
  status.setMinHeight(dp(32));
  rooms.addView(status,new LinearLayout.LayoutParams(-1,-2));
  power=new BorderedButton(this);
  power.setTextSize(24);
  power.setAllCaps(false);
  power.setMinHeight(dp(100));
  rooms.addView(power,new LinearLayout.LayoutParams(-1,-2));
  connect=new ConnectionButton(this);
  connect.setAllCaps(false);
  connect.setMinHeight(dp(48));
  rooms.addView(connect,new LinearLayout.LayoutParams(-1,-2));
  screen.addView(rooms,new ViewGroup.LayoutParams(-1,-2));

  ScrollView scroll=new ScrollView(this);
  scroll.setFillViewport(true);
  scroll.setBackgroundColor(SCREEN_COLOR);
  scroll.addView(screen,new ScrollView.LayoutParams(-1,-2));
  scroll.setOnApplyWindowInsetsListener((v,insets)->{
   android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
   v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
   return insets;
  });
  setContentView(scroll);
  scroll.requestApplyInsets();
  power.setOnClickListener(v->startBatch());
  connect.setOnClickListener(v->{if(gatt!=null){closeLink();render("Disconnected");}else scan();});
  render("Disconnected");
 }

 // Independent relay connections are unchanged; colors simply guide the next connection.
 void updateSpeakerConnectionColor(){
  if(connect!=null)connect.setHighlighted(relayPanel!=null&&relayPanel.isSystemOnCommandSent()&&ch==null&&!speakerWasConnected);
 }
 // Draw the edge ourselves so the Android theme cannot recolor or hide it.
 static class BorderedButton extends Button {
  final MainActivity activity;
  private final android.content.res.ColorStateList nativeTextColors;
  private boolean connectedHighlight;
  final android.graphics.Paint edge=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
  BorderedButton(MainActivity activity){
   super(activity);
   this.activity=activity;
   nativeTextColors=getTextColors();
  }
  void setConnectedHighlight(boolean connected){
   connectedHighlight=connected;
   if(connected)setTextColor(0xff000000);else setTextColor(nativeTextColors);
   invalidate();
  }
  final void drawButtonShape(android.graphics.Canvas canvas,int color,boolean filled){
   float stroke=activity.dp(2),r=activity.dp(6);
   float x=activity.dp(4)+stroke/2,y=activity.dp(6)+stroke/2;
   if(getWidth()<=2*x||getHeight()<=2*y)return;
   if(filled){
    edge.setStyle(android.graphics.Paint.Style.FILL);
    edge.setColor(color);
    canvas.drawRoundRect(x,y,getWidth()-x,getHeight()-y,r,r,edge);
   }
   edge.setStyle(android.graphics.Paint.Style.STROKE);
   edge.setStrokeWidth(stroke);
   edge.setColor(0xff000000);
   canvas.drawRoundRect(x,y,getWidth()-x,getHeight()-y,r,r,edge);
  }
  @Override protected void onDraw(android.graphics.Canvas canvas){
   if(connectedHighlight)drawButtonShape(canvas,0xffffeb3b,true);
   super.onDraw(canvas);
   drawButtonShape(canvas,0,false);
  }
 }
 static final class ConnectionButton extends BorderedButton {
  private boolean highlighted;
  ConnectionButton(MainActivity activity){
   super(activity);
   int left=getPaddingLeft(),top=getPaddingTop(),right=getPaddingRight(),bottom=getPaddingBottom();
   setBackgroundTintList(null);
   setBackground(null);
   setPadding(left,top,right,bottom);
   setTextColor(0xffffffff);
  }
  void setHighlighted(boolean highlighted){
   this.highlighted=highlighted;
   invalidate();
  }
  @Override protected void onDraw(android.graphics.Canvas canvas){
   // An opaque solid fill and border, independent of native button tint, ripple or disabled state.
   drawButtonShape(canvas,highlighted?0xff004b23:0xff555555,true);
   super.onDraw(canvas);
  }
 }
 private void styleTitle(TextView title,int color){
  title.setText("House Stereo 3.0");
  title.setTextSize(40);
  title.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.ITALIC);
  title.setTextColor(color);
  title.setGravity(Gravity.CENTER);
  title.setPadding(dp(4),dp(3),dp(4),dp(3));
 }
 private int titleOffset() {
  // The title sits half an inch below its original position.
  float dpi=getResources().getDisplayMetrics().ydpi;
  return Float.isFinite(dpi)&&dpi>0?Math.round(dpi*0.5f):dp(80);
 }
 private int dp(float size) { return Math.round(size*getResources().getDisplayMetrics().density); }

 // Position groups by the current usable viewport, not by a fixed phone resolution.
 // If text scaling, a short display, or landscape needs more room, allow scrolling.
 private final class StereoLayout extends ViewGroup {
  StereoLayout() { super(MainActivity.this); }
  @Override protected void onMeasure(int widthSpec,int heightSpec) {
   int width=MeasureSpec.getSize(widthSpec);
   int innerWidth=Math.max(0,width-getPaddingLeft()-getPaddingRight());
   int needed=getPaddingTop()+getPaddingBottom()+titleOffset()+2*dp(12);
   for(int i=0;i<getChildCount();i++) {
    View child=getChildAt(i);
    child.measure(MeasureSpec.makeMeasureSpec(innerWidth,MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
    needed+=child.getMeasuredHeight();
   }
   setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(needed,heightSpec));
  }
  @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
   View title=getChildAt(0),system=getChildAt(1),rooms=getChildAt(2);
   int top=getPaddingTop(),bottom=getHeight()-getPaddingBottom();
   int height=bottom-top,gap=dp(12),titleTop=top+titleOffset();
   int titleH=title.getMeasuredHeight(),systemH=system.getMeasuredHeight(),roomsH=rooms.getMeasuredHeight();
   int systemTop=Math.max(titleTop+titleH+gap,
       Math.min(top+height/3-systemH/2,bottom-roomsH-gap-systemH));
   int roomsTop=Math.max(systemTop+systemH+gap,
       Math.min(top+2*height/3-roomsH/2,bottom-roomsH));
   place(title,titleTop);
   place(system,systemTop);
   place(rooms,roomsTop);
  }
  private void place(View child,int y) {
   int x=getPaddingLeft();
   child.layout(x,y,x+child.getMeasuredWidth(),y+child.getMeasuredHeight());
  }
 }

 void render(String s){status.setText(s); power.setEnabled(ch!=null&&!busy); power.setConnectedHighlight(ch!=null); String room=last==null||last?"Living Room":"Bedroom"; String subtitle=last==null||last?"Connected to Bedroom":"Connected to Living Room"; android.text.SpannableString label=new android.text.SpannableString(room+"\n"+subtitle); label.setSpan(new android.text.style.RelativeSizeSpan(0.65f),room.length()+1,label.length(),0); power.setText(label); connect.setText(gatt==null?"Connect DSD Tech Speaker":"Disconnect"); connect.setEnabled(!scanning&&!initializing); updateSpeakerConnectionColor(); }
 boolean permitted(){return checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;}
 void scan(){
  if(!permitted()){requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_SCAN,android.Manifest.permission.BLUETOOTH_CONNECT},1);return;}
  if(adapter==null||!adapter.isEnabled()){render("Enable Bluetooth first");return;}
  if(scanning||gatt!=null)return;
  rememberedRoomAddress=getSharedPreferences(ADDRESS_PREFS,MODE_PRIVATE).getString(ROOM_ADDRESS,"");
  scanner=adapter.getBluetoothLeScanner();
  if(scanner==null){render("BLE scanner unavailable");return;}
  devices.clear();
  scanning=true;
  render("Looking for DSD Tech…");
  try{
   scanner.startScan(scanCallback);
   h.postDelayed(scanDeadline,6000);
  }catch(Exception e){stopScan();render("DSD Tech scan failed");}
 }
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){
  super.onRequestPermissionsResult(r,p,g);
  if(r==RelayPanel.PERMISSION_REQUEST){relayPanel.onPermissionResult();return;}
  if(r!=1)return;
  if(permitted())scan();else render("Nearby devices permission required");
 }
 final ScanCallback scanCallback=new ScanCallback(){
  @Override public void onScanResult(int t,ScanResult r){
   h.post(()->{
    if(!scanning||isDestroyed())return;
    BluetoothDevice d=r.getDevice();
    if(relayPanel.usesDevice(d))return;
    try{
     String address=d.getAddress();
     // A previously successful address takes priority, even if the module omits its name.
     if(!rememberedRoomAddress.isEmpty()&&rememberedRoomAddress.equalsIgnoreCase(address)){
      stopScan();link(d);return;
     }
     String advertised=r.getScanRecord()==null?null:r.getScanRecord().getDeviceName();
     if(RelayNames.matches("DSD Tech",advertised,d.getName(),d.getAlias()))
      devices.put(address,d);
    }catch(Exception e){stopScan();render("Unable to identify DSD Tech; check Bluetooth permission");}
   });
  }
  @Override public void onScanFailed(int e){
   h.post(()->{if(scanning){stopScan();render("DSD Tech scan failed: "+e);}});
  }
 };
 void stopScan(){
  h.removeCallbacks(scanDeadline);
  boolean wasScanning=scanning;
  scanning=false;
  if(wasScanning&&scanner!=null&&permitted())try{scanner.stopScan(scanCallback);}catch(Exception ignored){}
  scanner=null;
 }
 void choose(){
  if(devices.size()==1){link(devices.values().iterator().next());return;}
  if(devices.isEmpty())render("DSD Tech not found; check its power and Bluetooth name");
  else render("More than one DSD Tech found; turn off the other relay and retry");
 }
 void link(BluetoothDevice d){if(relayPanel.usesDevice(d)){render("Device is assigned to the system relay; DSD Tech must be separate");return;} try{gatt=d.connectGatt(this,false,callback,BluetoothDevice.TRANSPORT_LE);render("Connecting…");h.postDelayed(timeout,15000);}catch(Exception e){fail("Connection failed");}}
 final BluetoothGattCallback callback=new BluetoothGattCallback(){public void onConnectionStateChange(BluetoothGatt g,int s,int n){h.post(()->{if(g!=gatt)return;if(s!=0||n==BluetoothProfile.STATE_DISCONNECTED){fail("Disconnected");return;}if(n==BluetoothProfile.STATE_CONNECTED){if(!g.discoverServices())fail("Service discovery failed");}});} public void onServicesDiscovered(BluetoothGatt g,int s){h.post(()->{if(g!=gatt||ch!=null)return;h.removeCallbacks(timeout);BluetoothGattService svc=g.getService(service);ch=svc==null?null:svc.getCharacteristic(characteristic);if(s!=0||ch==null||(ch.getProperties()&12)==0){fail("Expected BLE write service not found");return;}getSharedPreferences(ADDRESS_PREFS,MODE_PRIVATE).edit().putString(ROOM_ADDRESS,g.getDevice().getAddress()).apply();speakerWasConnected=true;startInitialization();});} public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int s){h.post(()->{if(g!=gatt||!busy||c!=ch||(ch.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE)==0)return;h.removeCallbacks(timeout);if(s!=0){fail("Write failed; some relays may have changed");return;}channel++;h.postDelayed(()->{if(busy&&g==gatt)send();},120);});}};
 // Initialize all four relays on every successful DSD Tech connection.
 void startInitialization(){
  initializing=true;
  busy=true;
  last=null;
  target=true;
  channel=1;
  render("Initializing: turning all relays on…");
  send();
 }
 void startBatch(){
  if(ch==null||busy)return;
  target=last!=null&&!last;
  last=null;
  busy=true;
  channel=1;
  render("Sending four commands…");
  send();
 }
 void finishBatch(){
  if(initializing&&target){
   // Keep the controls disabled until the OFF phase is complete.
   target=false;
   channel=1;
   final BluetoothGatt link=gatt;
   render("Initializing: turning all relays off…");
   h.postDelayed(()->{if(initializing&&busy&&gatt==link)send();},500);
   return;
  }
  initializing=false;
  busy=false;
  last=target;
  render(target?"All ON commands sent":"All OFF commands sent");
 }
 void send(){
  if(gatt==null||ch==null){fail("Disconnected");return;}
  if(channel>4){finishBatch();return;}
  final BluetoothGatt link=gatt;
  int s=target?1:0;
  byte[] packet={(byte)0xa0,(byte)channel,(byte)s,(byte)(0xa0+channel+s)};
  final boolean response=(ch.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0;
  final int type=response?BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT:BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
  try{
   boolean ok;
   if(Build.VERSION.SDK_INT>=33)ok=link.writeCharacteristic(ch,packet,type)==BluetoothStatusCodes.SUCCESS;
   else{ch.setWriteType(type);ch.setValue(packet);ok=link.writeCharacteristic(ch);}
   if(!ok){fail("Write rejected; relay state unknown");return;}
   h.removeCallbacks(timeout);
   if(response)h.postDelayed(timeout,5000);
   else{
    channel++;
    h.postDelayed(()->{if(busy&&gatt==link)send();},250);
   }
  }catch(Exception e){fail("Write error; relay state unknown");}
 }
 void fail(String s){closeLink();render(s);} void closeLink(){h.removeCallbacks(timeout);initializing=false;busy=false;last=null;ch=null;BluetoothGatt old=gatt;gatt=null;if(old!=null)try{old.disconnect();old.close();}catch(Exception ignored){}}
 @Override protected void onDestroy(){stopScan();closeLink();if(relayPanel!=null)relayPanel.destroy();h.removeCallbacksAndMessages(null);super.onDestroy();}
}