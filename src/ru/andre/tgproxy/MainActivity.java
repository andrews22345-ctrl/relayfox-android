package ru.andre.tgproxy;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;

public final class MainActivity extends Activity {
 static final String DEFAULT_HOST="";
 static final int BG=0xff10171e,WHITE=0xffeff3f6,MUTED=0xff9caebd,MINT=0xff3fddba;
 private TextView status,dot,domainStatus,appStatus; private ImageView power; private View installUpdate;
 private final Handler timer=new Handler(Looper.getMainLooper());
 private final Runnable refresh=new Runnable(){public void run(){updateState();timer.postDelayed(this,800);}};
 int dp(float v){return (int)(getResources().getDisplayMetrics().density*v+.5f);}
 LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(1);return v;}
 TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);if(bold)v.setTypeface(Typeface.create("sans-serif-medium",0));return v;}
 void space(LinearLayout p,int h){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
 void flex(LinearLayout p,int min){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(min),1));}
 GradientDrawable shape(int top,int bottom,int radius,int border){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;}
 void tactile(View v){v.setOnTouchListener((w,e)->{int a=e.getActionMasked();if(a==0)w.animate().scaleX(.96f).scaleY(.96f).setDuration(90).start();if(a==1||a==3)w.animate().scaleX(1).scaleY(1).setDuration(150).start();return false;});}
 void raised(View v,boolean green,int radius){
  GradientDrawable face=shape(0xff303c47,0xff1a252f,radius,0xff4a5b68);
  v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x285ce6cb),face,shape(WHITE,WHITE,radius,0)));v.setElevation(dp(4));tactile(v);
 } View action(String title,int icon,boolean green,View.OnClickListener click){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER);row.setPadding(dp(10),dp(7),dp(10),dp(7));row.addView(new Glyph(icon,MINT),new LinearLayout.LayoutParams(dp(25),dp(25)));TextView label=text(title,17,icon==2?MINT:(green?WHITE:MINT),true);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.leftMargin=dp(10);row.addView(label,lp);raised(row,green,16);row.setClickable(true);row.setFocusable(true);row.setContentDescription(title);row.setOnClickListener(click);row.setMinimumHeight(dp(48));return row;}
 void divider(LinearLayout p){View v=new View(this);v.setBackgroundColor(0xff3b4a57);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.topMargin=dp(8);lp.bottomMargin=dp(8);p.addView(v,lp);}
 TextView updateRow(LinearLayout parent,String title,int icon,String badge){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(50));row.addView(new Glyph(icon,0xffbecad3),new LinearLayout.LayoutParams(dp(26),dp(26)));LinearLayout labels=column();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(14);row.addView(labels,lp);labels.addView(text(title,17,WHITE,true));space(labels,5);TextView value=text("Проверка…",14,MUTED,false);labels.addView(value);if(!badge.isEmpty()){TextView b=text(badge,14,MUTED,false);b.setPadding(dp(6),0,0,0);row.addView(b);}parent.addView(row,new LinearLayout.LayoutParams(-1,-2));return value;}
 public void onCreate(Bundle state){
  super.onCreate(state);DomainUpdates.load(new java.io.File(getFilesDir(),"cf-domains-v1.txt"));getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(0);if(Build.VERSION.SDK_INT>=29){getWindow().setStatusBarContrastEnforced(false);getWindow().setNavigationBarContrastEnforced(false);}
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);scroll.setBackgroundColor(BG);LinearLayout layout=column();layout.setPadding(dp(16),dp(12),dp(16),dp(8));scroll.addView(layout,new ScrollView.LayoutParams(-1,-1));layout.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(16),dp(12)+i.getSystemWindowInsetTop(),dp(16),dp(8)+i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
  LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);TextView brand=text("Tg-proxy",28,WHITE,true);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,-2,1);header.addView(brand,bp);layout.addView(header,new LinearLayout.LayoutParams(-1,dp(48)));
  flex(layout,12);LinearLayout stateRow=new LinearLayout(this);stateRow.setGravity(Gravity.CENTER);dot=text("●",20,MINT,false);stateRow.addView(dot);status=text("Прокси выключен",22,WHITE,true);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-2,-2);sp.leftMargin=dp(12);stateRow.addView(status,sp);layout.addView(stateRow,new LinearLayout.LayoutParams(-1,-2));space(layout,8);
  FrameLayout hero=new FrameLayout(this);power=new ImageView(this);power.setImageDrawable(new CircularPowerSurface());power.setScaleType(ImageView.ScaleType.FIT_CENTER);power.setClickable(true);power.setFocusable(true);tactile(power);power.setOnClickListener(v->{v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);if(ProxyService.running)stopService(new Intent(this,ProxyService.class));else startProxy();timer.postDelayed(()->updateState(),250);});hero.addView(power,new FrameLayout.LayoutParams(dp(276),dp(276),Gravity.CENTER));layout.addView(hero,new LinearLayout.LayoutParams(-1,dp(276)));flex(layout,8);
  View telegramButton=new ReferenceTelegramButton();telegramButton.setContentDescription("Подключить в Telegram");telegramButton.setClickable(true);telegramButton.setFocusable(true);tactile(telegramButton);telegramButton.setOnClickListener(v->openTelegram());layout.addView(telegramButton,new LinearLayout.LayoutParams(-1,dp(58)));space(layout,18);
  LinearLayout card=column();card.setPadding(dp(16),dp(14),dp(16),dp(10));card.setBackground(shape(0xff1b252f,0xff17212a,17,0xff435463));card.addView(text("Обновления",22,WHITE,true));space(card,12);domainStatus=updateRow(card,"Адреса серверов",3,"");divider(card);appStatus=updateRow(card,"Приложение",4,version());divider(card);View updateButton=new ReferenceUpdateButton();updateButton.setContentDescription("Проверить обновления");updateButton.setClickable(true);updateButton.setFocusable(true);tactile(updateButton);updateButton.setOnClickListener(v->{refreshDomains();AppUpdates.check(this,true);});card.addView(updateButton,new LinearLayout.LayoutParams(-1,dp(48)));installUpdate=action("Установить обновление",4,true,v->AppUpdates.download(this));LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,dp(52));ip.topMargin=dp(12);card.addView(installUpdate,ip);installUpdate.setVisibility(View.GONE);layout.addView(card,new LinearLayout.LayoutParams(-1,-2));flex(layout,8);TextView footer=text("Tg-proxy · "+version(),12,MUTED,false);footer.setGravity(Gravity.CENTER);layout.addView(footer,new LinearLayout.LayoutParams(-1,dp(20)));setContentView(scroll);updateState();
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},1);
 }
 void updateState(){boolean on=ProxyService.running;status.setText(on?"Прокси включён":"Прокси выключен");dot.setTextColor(on?MINT:0xff73818d);power.setContentDescription(on?"Выключить прокси":"Включить прокси");if(on){power.clearColorFilter();power.setImageAlpha(255);}else{ColorMatrix m=new ColorMatrix();m.setSaturation(0);power.setColorFilter(new ColorMatrixColorFilter(m));power.setImageAlpha(205);}String ds=DomainUpdates.status;if(ds.startsWith("Адреса обновлены"))ds="Обновлены автоматически";else if(ds.startsWith("Адреса: сохранённый"))ds="Сохранённый список";else if(ds.contains("сохранён прежний"))ds="Используется сохранённый список";else if(ds.contains("встроенный"))ds="Готовы к подключению";domainStatus.setText(ds);appStatus.setText(AppUpdates.status.replace("Обновления APK: ",""));installUpdate.setVisibility(AppUpdates.available!=null?View.VISIBLE:View.GONE);installUpdate.setEnabled(!AppUpdates.busy);installUpdate.setAlpha(AppUpdates.busy?.55f:1);}
 void refreshDomains(){new Thread(()->DomainUpdates.refresh(new java.io.File(getFilesDir(),"cf-domains-v1.txt")),"domain-update").start();}
 void startProxy(){if(getSharedPreferences("proxy",0).getBoolean("workerMode",false)){try{if(SecretStore.load(this).length()<32){toast("Проверь ключ в настройках");return;}}catch(Exception e){toast("Проверь ключ в настройках");return;}}try{startForegroundService(new Intent(this,ProxyService.class));}catch(Exception e){toast("Не удалось запустить прокси");}}
 void openTelegram(){if(!ProxyService.running){toast("Сначала включи прокси");return;}try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("tg://socks?server=127.0.0.1&port=10808")));}catch(ActivityNotFoundException e){toast("Telegram не установлен");}}
 void toast(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
 String version(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "—";}}
 public void onResume(){super.onResume();timer.removeCallbacks(refresh);timer.post(refresh);AppUpdates.check(this,false);}
 public void onPause(){timer.removeCallbacks(refresh);super.onPause();}
 final class CircularPowerSurface extends Drawable{
  final Bitmap image=BitmapFactory.decodeResource(getResources(),R.drawable.power_button);
  // Trim the source artwork's asymmetric margin and compress its slightly taller bezel
  // into one square. The actual outline is clipped to a mathematical circle.
  final Rect source=new Rect(108,110,1132,1152);final Paint paint=new Paint(3);
  public int getIntrinsicWidth(){return 220;}public int getIntrinsicHeight(){return 220;}
  public void draw(Canvas c){Rect b=getBounds();float side=Math.min(b.width(),b.height())*.88f,cx=b.exactCenterX(),cy=b.exactCenterY();RectF target=new RectF(cx-side/2,cy-side/2,cx+side/2,cy+side/2);Path circle=new Path();circle.addCircle(cx,cy,side/2,Path.Direction.CW);c.save();c.clipPath(circle);c.drawBitmap(image,source,target,paint);c.restore();}
  public void setAlpha(int a){paint.setAlpha(a);invalidateSelf();}public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
 // Keep the approved capsule artwork, but draw foreground at screen resolution.
 // Only blank background strips are stretched; no bitmap lettering is magnified.
 abstract class SharpReferenceButton extends View{
  final Bitmap image;Bitmap background;final int cropTop,artWidth,artHeight;final String label;final boolean telegram;
  final Paint bitmapPaint=new Paint(3),ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
  SharpReferenceButton(int resource,int top,int width,int height,String title,boolean isTelegram){super(MainActivity.this);image=BitmapFactory.decodeResource(getResources(),resource);cropTop=top;artWidth=width;artHeight=height;label=title;telegram=isTelegram;ink.setColor(0xff3fddba);ink.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));background=Bitmap.createBitmap(artWidth,artHeight,Bitmap.Config.ARGB_8888);Canvas surface=new Canvas(background);strip(surface,0,68,0,68);strip(surface,artWidth-68,artWidth,artWidth-68,artWidth);Paint fill=new Paint();for(int y=0;y<artHeight;y++){fill.setShader(new LinearGradient(68,0,artWidth-68,0,image.getPixel(68,cropTop+y),image.getPixel(artWidth-69,cropTop+y),Shader.TileMode.CLAMP));surface.drawRect(68,y,artWidth-68,y+1,fill);}}
  void strip(Canvas c,int left,int right,float dstLeft,float dstRight){c.drawBitmap(image,new Rect(left,cropTop,right,cropTop+artHeight),new RectF(dstLeft,0,dstRight,artHeight),bitmapPaint);}
  protected void onDraw(Canvas c){super.onDraw(c);float scale=Math.min(getWidth()/(float)artWidth,getHeight()/(float)artHeight);c.save();c.translate((getWidth()-artWidth*scale)/2,(getHeight()-artHeight*scale)/2);c.scale(scale,scale);
   // Preserve the original end caps, bevel, shadows and vertical face gradient.
   c.drawBitmap(background,0,0,bitmapPaint);
   ink.setStyle(Paint.Style.FILL);ink.setTextSize(20);float icon=22,gap=13,total=icon+gap+ink.measureText(label),left=(artWidth-total)/2,cy=telegram?28:24;
   Paint.FontMetrics fm=ink.getFontMetrics();c.drawText(label,left+icon+gap,cy-(fm.ascent+fm.descent)/2,ink);
   c.save();c.translate(left,cy-icon/2);c.scale(icon/24,icon/24);Path path=new Path();
   if(telegram){path.moveTo(1,10);path.lineTo(23,1);path.lineTo(18.5f,23);path.lineTo(11.5f,17);path.lineTo(7,21);path.lineTo(8,13.5f);path.lineTo(18,6);path.lineTo(5.5f,12);path.close();c.drawPath(path,ink);}
   else{ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(2);ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeJoin(Paint.Join.ROUND);c.drawArc(new RectF(2.5f,2.5f,21.5f,21.5f),190,150,false,ink);c.drawArc(new RectF(2.5f,2.5f,21.5f,21.5f),10,150,false,ink);path.moveTo(21.5f,2);path.lineTo(21.5f,8);path.lineTo(15.5f,8);path.moveTo(2.5f,22);path.lineTo(2.5f,16);path.lineTo(8.5f,16);c.drawPath(path,ink);}
   c.restore();c.restore();
  }
  public CharSequence getAccessibilityClassName(){return "android.widget.Button";}
 }
 final class ReferenceTelegramButton extends SharpReferenceButton{
  ReferenceTelegramButton(){super(R.drawable.telegram_reference,39,414,65,"Подключить в Telegram",true);}
 }
 final class ReferenceUpdateButton extends SharpReferenceButton{
  ReferenceUpdateButton(){super(R.drawable.updates_reference,14,396,51,"Проверить обновления",false);}
 }
 final class Glyph extends View{
  final int kind,color;final Paint p=new Paint(3);Glyph(int k,int color){super(MainActivity.this);kind=k;this.color=color;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
  protected void onDraw(Canvas c){super.onDraw(c);c.save();float size=Math.min(getWidth(),getHeight());c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/48,size/48);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.6f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);Path path=new Path();
   if(kind==0){p.setStrokeWidth(3.2f);path.moveTo(5,30);path.lineTo(9,8);path.lineTo(18,15);path.lineTo(30,15);path.lineTo(39,8);path.lineTo(43,30);path.lineTo(24,46);path.close();c.drawPath(path,p);p.setStyle(Paint.Style.FILL);path.reset();path.moveTo(9,9);path.lineTo(18,16);path.lineTo(30,16);path.lineTo(39,9);path.lineTo(40,29);path.cubicTo(32,26,29,30,24,35);path.cubicTo(19,30,15,26,8,29);path.close();c.drawPath(path,p);}
   else if(kind==1){for(int i=0;i<16;i++){double a=Math.PI*2*i/16-Math.PI/2;float r=i%2==0?19:15,x=24+(float)Math.cos(a)*r,y=24+(float)Math.sin(a)*r;if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}path.close();c.drawPath(path,p);c.drawCircle(24,24,6,p);}
   else if(kind==2){p.setStyle(Paint.Style.FILL);path.moveTo(4,21);path.lineTo(43,5);path.lineTo(35,42);path.lineTo(23,32);path.lineTo(16,39);path.lineTo(17,26);path.lineTo(34,14);path.lineTo(13,25);path.close();c.drawPath(path,p);}
   else if(kind==3){c.drawCircle(24,24,19,p);c.drawOval(new RectF(15,5,33,43),p);c.drawLine(5,24,43,24,p);c.drawArc(new RectF(7,7,41,23),0,180,false,p);c.drawArc(new RectF(7,25,41,41),180,180,false,p);}
   else if(kind==4){c.drawLine(24,4,24,30,p);c.drawLine(15,21,24,30,p);c.drawLine(33,21,24,30,p);path.moveTo(7,30);path.lineTo(7,40);path.quadTo(7,43,10,43);path.lineTo(38,43);path.quadTo(41,43,41,40);path.lineTo(41,30);c.drawPath(path,p);}
   else{p.setStrokeWidth(3.2f);path.moveTo(8,20);path.cubicTo(8,11,14,7,23,7);path.cubicTo(31,7,37,12,38,19);c.drawPath(path,p);path.reset();path.moveTo(38,9);path.lineTo(38,20);path.lineTo(27,20);c.drawPath(path,p);path.reset();path.moveTo(40,28);path.cubicTo(40,37,34,41,25,41);path.cubicTo(17,41,11,36,10,29);c.drawPath(path,p);path.reset();path.moveTo(10,39);path.lineTo(10,28);path.lineTo(21,28);c.drawPath(path,p);}c.restore();
  }
 }
}








