package com.elitebook.reader;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.text.Html;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.util.concurrent.*;
/** Elite Book reader v1.0.4 — PDF reader PORTED from পাঠ্য বই Textbook
 *  (PageView.java + Logic.java copied verbatim, package only; wiring below
 *  follows Textbook ReaderActivity: continuous scroll, fit-width, pinch
 *  zoom/pan, tap edge, Aa sheet, highlight/bookmark/share/night).
 *  Mohammad's v1.0.2 screenshots: PDF page 23 zoom-cropped stuck (Elite's
 *  reinvented per-page zoom), EPUB chapter 1/36 with no next chapter.
 *  EPUB now continuous-scrolls all chapters in the same chrome. */
public class ReaderActivity extends Activity{
 String id,title,author,format,path;
 boolean night=false,continuous=true,paperMode=false,keepAwake=false;
 FrameLayout root;LinearLayout bar,penBar;FrameLayout content;ScrollView scroll;
 boolean chromeShown=true;int statusInset=0;float lastScrollPos=-1;
 final android.os.Handler uiHandler=new android.os.Handler(android.os.Looper.getMainLooper());
 Runnable savePosTask;long openStartedAt=0;View loadingView;boolean restoring=false;
 TextView titleTv,pageTv,pageBubble;
 OutlineIcon bookmarkIcon;LinearLayout bookmarkWrap;
 // --- Textbook PDF state (ported) ---
 PdfRenderer renderer;ParcelFileDescriptor fd;PageView pageView;
 final Object renderLock=new Object();
 int page=0,pageCount=0;float pageAspect=1.35f;Bitmap currentBitmap;
 ExecutorService renderExec=Executors.newSingleThreadExecutor();
 // --- EPUB state ---
 List<String> chapters=new ArrayList<>(),chapterTitles=new ArrayList<>();
 Map<Integer,View> chapterViews=new HashMap<>();LinearLayout epubCol;
 int loadedStart=0,loadedEnd=-1;boolean expanding=false;
 int chapter=0;float fontSize=18;float resumeFrac=0;
 long resumeAt=0;
 String t(String en,String bn){return Store.t(this,en,bn);}
 int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
 int barBg(){return night?0xFF0B2E35:0xFF14424F;} // Textbook teal
 GradientDrawable circleBg(int color){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(24));return g;}
 GradientDrawable round(int color,float r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;}
 TextView tv(String s,float size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);
  v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);return v;}
 SharedPreferences prefs(){return Store.prefs(this);}

 protected void onCreate(Bundle s){super.onCreate(s);
  registerPredictiveBack(); // Textbook v1.0.5 predictive/gesture back
  id=getIntent().getStringExtra("id");title=getIntent().getStringExtra("title");
  author=getIntent().getStringExtra("author");format=getIntent().getStringExtra("format");path=getIntent().getStringExtra("path");
  night=prefs().getBoolean("night",false);
  continuous=prefs().getBoolean("continuous",true);
  paperMode=prefs().getBoolean("paperMode",false);
  keepAwake=prefs().getBoolean("keepAwake",false);
  fontSize=prefs().getFloat("fontSize",18);
  page=prefs().getInt("page_"+id,0);chapter=prefs().getInt("chap_"+id,0);
  if(keepAwake)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  openStartedAt=System.currentTimeMillis();
  root=new FrameLayout(this);
  content=new FrameLayout(this);root.addView(content,new FrameLayout.LayoutParams(-1,-1));
  buildTopBar();
  FrameLayout.LayoutParams barLp=new FrameLayout.LayoutParams(-1,-2);barLp.gravity=Gravity.TOP;
  root.addView(bar,barLp);
  penBar=buildPenBar();penBar.setVisibility(View.GONE);
  FrameLayout.LayoutParams penLp=new FrameLayout.LayoutParams(-1,-2);penLp.gravity=Gravity.TOP;
  root.addView(penBar,penLp);
  root.setOnApplyWindowInsetsListener((v,in)->{
   statusInset=Math.max(0,Math.min(in.getSystemWindowInsetTop(),dp(80)));
   bar.setPadding(dp(6),statusInset+dp(8),dp(6),dp(8));
   FrameLayout.LayoutParams pl=(FrameLayout.LayoutParams)penBar.getLayoutParams();
   pl.topMargin=statusInset+dp(64);penBar.setLayoutParams(pl);
   if(pageView!=null){pageView.topPad=statusInset+dp(72);pageView.invalidate();}
   return in;});
  // Textbook page bubble, centre-right, tap = go to page/chapter
  pageBubble=tv("",13,0xFFFFFFFF,true);pageBubble.setGravity(Gravity.CENTER);
  pageBubble.setBackground(circleBg(0xCC14532D));pageBubble.setPadding(dp(8),dp(6),dp(8),dp(6));
  pageBubble.setOnClickListener(v->goTo());
  FrameLayout.LayoutParams pblp=new FrameLayout.LayoutParams(-2,-2);
  pblp.gravity=Gravity.CENTER_VERTICAL|Gravity.END;pblp.rightMargin=dp(8);
  content.addView(pageBubble,pblp);
  // honest loading indicator until first page/chapter is on screen
  LinearLayout loadBox=new LinearLayout(this);loadBox.setOrientation(LinearLayout.VERTICAL);
  loadBox.setGravity(Gravity.CENTER);
  ProgressBar spin=new ProgressBar(this);loadBox.addView(spin);
  TextView loadTv=tv(t("Opening book…","বই খুলছে…"),15,0xFF6B7280,true);
  loadTv.setPadding(0,dp(12),0,0);loadBox.addView(loadTv);
  loadingView=loadBox;
  content.addView(loadingView,new FrameLayout.LayoutParams(-1,-1));
  bar.bringToFront();penBar.bringToFront();
  setContentView(root);applyTheme();
  if(format.equals("pdf"))openPdf();else openEpub();
 }
 void buildTopBar(){
  bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);bar.setGravity(Gravity.CENTER_VERTICAL);
  bar.setPadding(dp(6),dp(8),dp(6),dp(8));
  bar.addView(topIconBtn("back",t("Back","ফিরুন"),v->finish()),new LinearLayout.LayoutParams(dp(44),dp(48)));
  LinearLayout titles=new LinearLayout(this);titles.setOrientation(LinearLayout.VERTICAL);
  titles.setPadding(dp(8),0,dp(4),0);
  titleTv=tv(title,17,0xFFFFFFFF,true);titleTv.setSingleLine(true);
  titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
  try{titleTv.setAutoSizeTextTypeUniformWithConfiguration(12,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);}catch(Throwable ignored){}
  pageTv=tv("",12.5f,0xFFC7D8DC,false);pageTv.setSingleLine(true);
  pageTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
  titles.addView(titleTv);titles.addView(pageTv);
  bar.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
  bookmarkIcon=new OutlineIcon(this,"bookmark",Color.WHITE);
  bookmarkWrap=new LinearLayout(this);bookmarkWrap.setGravity(Gravity.CENTER);
  bookmarkWrap.setBackground(circleBg(0x33FFFFFF));
  bookmarkWrap.addView(bookmarkIcon,new LinearLayout.LayoutParams(dp(25),dp(25)));
  bookmarkWrap.setContentDescription(t("Bookmark","বুকমার্ক"));
  bookmarkWrap.setOnClickListener(v->toggleBookmark());
  bookmarkWrap.setOnLongClickListener(v->{savedBookmarks();return true;});
  LinearLayout.LayoutParams bmlp=new LinearLayout.LayoutParams(dp(46),dp(46));bmlp.rightMargin=dp(6);
  bar.addView(bookmarkWrap,bmlp);
  ImageButton shareBtn=shareIconBtn(dp(24));
  shareBtn.setContentDescription(t("Share","শেয়ার"));
  shareBtn.setOnClickListener(v->share());
  shareBtn.setBackground(circleBg(0x33FFFFFF));
  LinearLayout.LayoutParams shlp=new LinearLayout.LayoutParams(dp(46),dp(46));shlp.rightMargin=dp(6);
  bar.addView(shareBtn,shlp);
  TextView aa=tv("Aa",19,0xFFFFFFFF,true);aa.setGravity(Gravity.CENTER);
  aa.setBackground(circleBg(0x33FFFFFF));
  aa.setContentDescription(t("Reading settings","পড়ার সেটিংস"));
  aa.setOnClickListener(v->textSettings());
  bar.addView(aa,new LinearLayout.LayoutParams(dp(46),dp(46)));
 }
 View topIconBtn(String kind,String desc,View.OnClickListener click){
  LinearLayout wrap=new LinearLayout(this);wrap.setGravity(Gravity.CENTER);
  wrap.addView(new OutlineIcon(this,kind,kind.equals("back")?Color.WHITE:OutlineIcon.BLUE),
   new LinearLayout.LayoutParams(dp(25),dp(25)));
  wrap.setContentDescription(desc);wrap.setOnClickListener(click);return wrap;
 }
 Bitmap shareBitmap(){try(InputStream in=getAssets().open("share_icon.png")){
   return BitmapFactory.decodeStream(in);}catch(Exception e){return null;}}
 ImageButton shareIconBtn(int iconDp){
  ImageButton b=new ImageButton(this);Bitmap bm=shareBitmap();
  if(bm!=null)b.setImageBitmap(bm);else b.setImageResource(android.R.drawable.ic_menu_share);
  b.setColorFilter(Color.WHITE);b.setScaleType(ImageView.ScaleType.FIT_CENTER);
  b.setBackgroundColor(Color.TRANSPARENT);
  int pad=Math.max(0,(dp(42)-iconDp)/2);b.setPadding(pad,pad,pad,pad);return b;
 }
 // ---- Textbook highlight pen bar (ported) ----
 LinearLayout buildPenBar(){
  LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);
  bar.setGravity(Gravity.CENTER_VERTICAL);
  bar.setBackgroundColor(night?0xFF1F2937:0xFFFFFBEB);
  bar.setPadding(dp(10),dp(6),dp(10),dp(6));
  int[] colors={0x66FFEB3B,0x664ADE80,0x66F472B6,0x6660A5FA,0x66FB923C};
  String[] names={"Yellow","Green","Pink","Blue","Orange"};
  for(int i=0;i<colors.length;i++){
   final int c=colors[i];final String nm=names[i];
   View dot=new View(this);
   GradientDrawable dg=new GradientDrawable();
   dg.setShape(GradientDrawable.OVAL);dg.setColor(c|0xFF000000);dg.setStroke(dp(1),0x33000000);
   dot.setBackground(dg);dot.setContentDescription(nm+" marker");
   LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(dp(26),dp(26));
   dlp.setMargins(dp(6),dp(4),dp(6),dp(4));dot.setLayoutParams(dlp);
   dot.setOnClickListener(v->{if(pageView!=null){pageView.penColor=c;pageView.eraserMode=false;}
    Toast.makeText(this,nm+" marker",Toast.LENGTH_SHORT).show();});
   bar.addView(dot);}
  bar.addView(topIconBtn("eraser",t("Eraser","মুছুন"),v->{if(pageView!=null)pageView.eraserMode=true;
   Toast.makeText(this,t("Eraser — tap a highlight to remove","ইরেজার — হাইলাইটে চাপ দিন"),Toast.LENGTH_SHORT).show();}),
   new LinearLayout.LayoutParams(dp(42),dp(42)));
  bar.addView(topIconBtn("undo",t("Undo","ফিরিয়ে নিন"),v->{if(pageView==null||!pageView.undoStroke())
   Toast.makeText(this,t("Nothing to undo","ফিরিয়ে নেওয়ার কিছু নেই"),Toast.LENGTH_SHORT).show();}),
   new LinearLayout.LayoutParams(dp(42),dp(42)));
  bar.addView(topIconBtn("trash",t("Clear highlights","হাইলাইট মুছুন"),v->new AlertDialog.Builder(this)
   .setTitle(t("Clear highlights on this page?","এই পৃষ্ঠার হাইলাইট মুছবেন?"))
   .setPositiveButton(t("Clear","মুছুন"),(d,i)->{if(pageView!=null)pageView.clearStrokes();})
   .setNegativeButton(t("Cancel","বাতিল"),null).show()),
   new LinearLayout.LayoutParams(dp(42),dp(42)));
  Button done=pillBtn(t("Done","হয়ে গেছে"),true);
  done.setOnClickListener(v->togglePen());
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(84),dp(40));lp.leftMargin=dp(6);
  bar.addView(done,lp);
  return bar;
 }
 void togglePen(){
  if(pageView==null)return;
  pageView.highlightMode=!pageView.highlightMode;
  penBar.setVisibility(pageView.highlightMode?View.VISIBLE:View.GONE);
  if(pageView.highlightMode)Toast.makeText(this,t("Draw on the page to highlight","হাইলাইট করতে পৃষ্ঠায় আঁকুন"),Toast.LENGTH_SHORT).show();
 }
 void applyTheme(){
  root.setBackgroundColor(night?0xFF111827:0xFFF1F5F9);
  bar.setBackgroundColor(barBg());
  titleTv.setTextColor(0xFFFFFFFF);pageTv.setTextColor(0xFFC7D8DC);
  if(pageView!=null){pageView.night=night;pageView.paperMode=paperMode;pageView.invalidate();}
 }
 // ---- v1.0.4 immersive chrome: hide on scroll down, tap middle toggles.
 // Bar/bubble are overlays, so hiding never resizes content or loses place.
 void setChrome(boolean show,boolean animate){
  if(penBar!=null&&penBar.getVisibility()==View.VISIBLE)show=true;
  chromeShown=show;
  for(View v:new View[]{bar,pageBubble}){
   if(v==null)continue;v.animate().cancel();
   if(show){v.setVisibility(View.VISIBLE);
    if(animate)v.animate().alpha(1f).translationY(0f).setDuration(200).start();
    else{v.setAlpha(1f);v.setTranslationY(0f);}}
   else if(animate){final View fv=v;
    v.animate().alpha(0f).translationY(v==bar?-dp(30):0f).setDuration(200)
     .withEndAction(()->{if(!chromeShown)fv.setVisibility(View.GONE);}).start();}
   else{v.setAlpha(0f);v.setVisibility(View.GONE);}}
 }
 void toggleChrome(){setChrome(!chromeShown,true);}
 void maybeHideChrome(float pos){
  if(restoring||!chromeShown)return;
  if(lastScrollPos>=0&&pos-lastScrollPos>0.012f)setChrome(false,true);
  lastScrollPos=pos;
 }
 void hideLoading(){
  if(loadingView!=null)loadingView.setVisibility(View.GONE);
  long ms=System.currentTimeMillis()-openStartedAt;
  android.util.Log.d("EliteBook","open "+format+" "+ms+"ms");
  prefs().edit().putLong("lastOpenMs",ms).apply();
 }
 // ---- v1.0.4 exact resume: page/chapter + scroll fraction, debounced ----
 void saveExactPosition(){
  SharedPreferences.Editor e=prefs().edit();
  e.putInt("page_"+id,page).putInt("chap_"+id,chapter).putString("lastBook",id);
  if(format.equals("pdf")&&pageView!=null&&continuous)
   e.putFloat("pos_"+id,pageView.continuousPosition());
  if(format.equals("epub"))e.putFloat("pos_"+id,chapter+epubFrac());
  e.apply();
 }
 void scheduleSavePosition(){
  if(savePosTask!=null)uiHandler.removeCallbacks(savePosTask);
  savePosTask=this::saveExactPosition;
  uiHandler.postDelayed(savePosTask,400);
 }
 float epubFrac(){
  if(scroll==null)return resumeFrac;
  View sec=chapterViews.get(chapter);
  if(sec==null||sec.getHeight()<=0)return resumeFrac;
  float f=(scroll.getScrollY()-sec.getTop())/(float)sec.getHeight();
  return Math.max(0f,Math.min(0.999f,f));
 }
 void saveProgress(int pct){prefs().edit().putInt("prog_"+id,Math.max(0,Math.min(100,pct)))
  .putInt("page_"+id,page).putInt("chap_"+id,chapter).apply();Store.addReadingDay(this);}
 // ---- bookmarks (Elite prefs format preserved: id|pos|label) ----
 String bookmarkKey(){
  String pos=format.equals("pdf")?String.valueOf(page):String.valueOf(chapter);
  String label=format.equals("pdf")?t("Page ","পৃষ্ঠা ")+(page+1)
   :(chapterTitles.size()>chapter?chapterTitles.get(chapter):t("Chapter ","অধ্যায় ")+(chapter+1));
  return id+"|"+pos+"|"+label;
 }
 void updateBookmarkIcon(){
  boolean on=prefs().getStringSet("bookmarks",new HashSet<String>()).contains(bookmarkKey());
  bookmarkIcon.setFilled(on);bookmarkIcon.setAlpha(on?1f:0.75f);
 }
 void toggleBookmark(){
  String key=bookmarkKey();String label=key.substring(key.lastIndexOf('|')+1);
  Set<String>bm=new HashSet<>(prefs().getStringSet("bookmarks",new HashSet<String>()));
  if(bm.contains(key)){bm.remove(key);Toast.makeText(this,t("Bookmark removed","বুকমার্ক সরানো হয়েছে"),Toast.LENGTH_SHORT).show();}
  else{bm.add(key);Toast.makeText(this,t("Bookmarked ","বুকমার্ক হয়েছে ")+label,Toast.LENGTH_SHORT).show();}
  prefs().edit().putStringSet("bookmarks",bm).apply();updateBookmarkIcon();
 }
 void savedBookmarks(){
  Set<String>bm=prefs().getStringSet("bookmarks",new HashSet<String>());
  List<String>labels=new ArrayList<>();List<Integer>pos=new ArrayList<>();
  for(String s:bm){String[]p=s.split("\\|",-1);
   if(p.length>=3&&p[0].equals(id)){labels.add(p[2]);try{pos.add(Integer.parseInt(p[1]));}catch(Exception e){pos.add(0);}}}
  if(labels.isEmpty()){Toast.makeText(this,t("No bookmarks in this book","এই বইয়ে বুকমার্ক নেই"),Toast.LENGTH_SHORT).show();return;}
  new AlertDialog.Builder(this).setTitle(t("Saved bookmarks","সংরক্ষিত বুকমার্ক"))
   .setItems(labels.toArray(new String[0]),(d,w)->{
    if(format.equals("pdf"))goTo(pos.get(w));else scrollToChapter(pos.get(w),false);})
   .setNegativeButton(t("Close","বন্ধ"),null).show();
 }
 void contents(){
  if(format.equals("epub")&&!chapterTitles.isEmpty()){
   new AlertDialog.Builder(this).setTitle(t("Contents","সূচি"))
    .setItems(chapterTitles.toArray(new String[0]),(d,w)->scrollToChapter(w,false))
    .setNegativeButton(t("Close","বন্ধ"),null).show();
  }else{
   // Textbook contents: honest page-section jumps + bookmarks
   List<String>labels=new ArrayList<>();List<Integer>targets=new ArrayList<>();
   for(int p=0;p<pageCount;p+=10){labels.add(t("Page ","পৃষ্ঠা ")+(p+1)+" – "+Math.min(pageCount,p+10));targets.add(p);}
   new AlertDialog.Builder(this).setTitle(t("Contents","সূচি"))
    .setItems(labels.toArray(new String[0]),(d,w)->goTo(targets.get(w)))
    .setNegativeButton(t("Close","বন্ধ"),null).show();}
 }
 void goTo(){
  EditText e=new EditText(this);e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
  e.setTextColor(0xFF111827);e.setHintTextColor(0xFF6B7280);
  int max=format.equals("pdf")?pageCount:chapters.size();e.setHint("1 – "+max);
  new AlertDialog.Builder(this).setTitle(format.equals("pdf")?t("Go to page","পৃষ্ঠায় যান"):t("Go to chapter","অধ্যায়ে যান"))
   .setView(e).setPositiveButton(t("Go","যান"),(d,w)->{try{int n=Integer.parseInt(e.getText().toString().trim())-1;
    if(format.equals("pdf"))goTo(n);else scrollToChapter(n,false);}catch(Exception x){}})
   .setNegativeButton(t("Cancel","বাতিল"),null).show();
 }
 // ---- Aa reading-settings sheet (Textbook port, Elite prefs) ----
 Button pillBtn(String text,boolean primary){
  Button b=new Button(this);b.setText(text);b.setTextSize(15);b.setAllCaps(false);
  b.setTypeface(Typeface.DEFAULT_BOLD);
  b.setTextColor(primary?0xFFFFFFFF:0xFF111827);
  GradientDrawable g=new GradientDrawable();g.setColor(primary?0xFF2563EB:0xFFEEF2F7);
  g.setStroke(dp(1),0xFFD7DEE8);g.setCornerRadius(dp(12));b.setBackground(g);b.setSingleLine(true);
  try{b.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);}catch(Throwable ignored){}
  return b;
 }
 View switchRow(String title,String desc,boolean on,java.util.function.Consumer<Boolean> change){
  LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
  row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(4),dp(12),dp(4),dp(12));
  LinearLayout texts=new LinearLayout(this);texts.setOrientation(LinearLayout.VERTICAL);
  texts.addView(tv(title,16,0xFF111827,true));texts.addView(tv(desc,13,0xFF6B7280,false));
  row.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
  Switch sw=new Switch(this);sw.setChecked(on);
  sw.setOnCheckedChangeListener((b,checked)->change.accept(checked));
  row.addView(sw);return row;
 }
 void textSettings(){
  ScrollView sheetScroll=new ScrollView(this);sheetScroll.setBackgroundColor(0xFFFFFFFF);
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setBackgroundColor(0xFFFFFFFF);box.setPadding(dp(20),dp(8),dp(20),dp(14));
  sheetScroll.addView(box);
  int sub=0xFF6B7280;
  final AlertDialog[] dlg=new AlertDialog[1];
  if(format.equals("pdf")){
   box.addView(tv(t("Page turn style","পাতা উল্টানোর ধরন"),15,sub,true));
   LinearLayout turn=new LinearLayout(this);turn.setOrientation(LinearLayout.HORIZONTAL);
   Button vert=pillBtn(t("↕  Up–Down","↕  উপর-নিচে"),continuous);
   Button horiz=pillBtn(t("↔  Left–Right","↔  ডানে-বামে"),!continuous);
   vert.setOnClickListener(v->{if(!continuous)setContinuousMode(true);if(dlg[0]!=null)dlg[0].dismiss();});
   horiz.setOnClickListener(v->{if(continuous)setContinuousMode(false);if(dlg[0]!=null)dlg[0].dismiss();});
   LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,dp(54),1);tp.topMargin=dp(8);tp.rightMargin=dp(6);
   LinearLayout.LayoutParams tp2=new LinearLayout.LayoutParams(0,dp(54),1);tp2.topMargin=dp(8);tp2.leftMargin=dp(6);
   turn.addView(vert,tp);turn.addView(horiz,tp2);box.addView(turn);
  }
  TextView eye=tv(t("Eye comfort","চোখের আরাম"),15,sub,true);eye.setPadding(0,dp(14),0,0);box.addView(eye);
  box.addView(switchRow(t("Night mode","নাইট মোড"),t("Inverted colours, easy in dark","উল্টো রং, অন্ধকারে আরামদায়ক"),night,on->{
   night=on;prefs().edit().putBoolean("night",on).apply();applyTheme();
   if(format.equals("epub"))showEpubContinuous(chapter);}));
  box.addView(switchRow(t("Paper colour","কাগজের রং"),t("Light yellow, less eye strain","হালকা হলুদ, চোখে কম চাপ"),paperMode,on->{
   paperMode=on;prefs().edit().putBoolean("paperMode",on).apply();applyTheme();
   if(format.equals("epub"))showEpubContinuous(chapter);}));
  box.addView(switchRow(t("Keep screen awake","স্ক্রিন জেগে থাকুক"),t("Screen will not turn off while reading","পড়ার সময় স্ক্রিন বন্ধ হবে না"),keepAwake,on->{
   keepAwake=on;prefs().edit().putBoolean("keepAwake",on).apply();
   if(on)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
   else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}));
  TextView bl=tv(t("Brightness","উজ্জ্বলতা"),15,sub,true);bl.setPadding(0,dp(14),0,0);box.addView(bl);
  SeekBar bright=new SeekBar(this);bright.setMax(100);
  float cur=getWindow().getAttributes().screenBrightness;
  bright.setProgress(cur<0?60:(int)(cur*100));
  bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar sb,int p,boolean user){if(!user)return;
    WindowManager.LayoutParams lp=getWindow().getAttributes();
    lp.screenBrightness=Math.max(0.05f,p/100f);getWindow().setAttributes(lp);}
   public void onStartTrackingTouch(SeekBar sb){}
   public void onStopTrackingTouch(SeekBar sb){}});
  box.addView(bright);
  LinearLayout sizeRow=new LinearLayout(this);sizeRow.setOrientation(LinearLayout.HORIZONTAL);
  sizeRow.setGravity(Gravity.CENTER_VERTICAL);sizeRow.setPadding(0,dp(10),0,0);
  sizeRow.addView(tv(format.equals("epub")?t("Font size","ফন্টের আকার"):t("Zoom","জুম"),15,sub,true),
   new LinearLayout.LayoutParams(0,-2,1));
  Button minus=pillBtn("A−",false),plus=pillBtn("A+",false);
  minus.setOnClickListener(v->changeSize(-1));plus.setOnClickListener(v->changeSize(1));
  sizeRow.addView(minus,new LinearLayout.LayoutParams(dp(64),dp(46)));
  LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(64),dp(46));pp.leftMargin=dp(8);
  sizeRow.addView(plus,pp);box.addView(sizeRow);
  TextView tools=tv(t("Reader tools","রিডার"),15,sub,true);tools.setPadding(0,dp(16),0,dp(6));box.addView(tools);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle(t("Reading settings","পড়ার সেটিংস"))
   .setView(sheetScroll).setNegativeButton(t("Close","বন্ধ"),null).create();
  dlg[0]=dialog;
  String[][] rows=format.equals("pdf")?new String[][]{
    {"pen",t("Highlight","হাইলাইট")},{"contents",t("Contents","সূচি")},
    {"bookmark",t("Saved bookmarks","সংরক্ষিত বুকমার্ক")},{"goto",t("Go to page…","পৃষ্ঠায় যান…")},
    {"trash",t("Clear highlights","হাইলাইট মুছুন")}}
   :new String[][]{{"contents",t("Contents","সূচি")},{"bookmark",t("Saved bookmarks","সংরক্ষিত বুকমার্ক")},
    {"goto",t("Go to chapter…","অধ্যায়ে যান…")}};
  for(String[] r:rows){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(16),0,dp(16),0);
   GradientDrawable g=new GradientDrawable();g.setColor(0xFFEEF2F7);
   g.setStroke(dp(1),0xFFD7DEE8);g.setCornerRadius(dp(12));row.setBackground(g);
   row.addView(new OutlineIcon(this,r[0].equals("goto")?"contents":r[0],OutlineIcon.BLUE),
    new LinearLayout.LayoutParams(dp(24),dp(24)));
   TextView lab=tv(r[1],15,0xFF111827,true);lab.setPadding(dp(12),0,0,0);
   row.addView(lab,new LinearLayout.LayoutParams(0,-2,1));
   row.setOnClickListener(v->{dialog.dismiss();
    if(r[0].equals("pen"))togglePen();
    else if(r[0].equals("contents"))contents();
    else if(r[0].equals("bookmark"))savedBookmarks();
    else if(r[0].equals("goto"))goTo();
    else if(pageView!=null)pageView.clearStrokes();});
   LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(50));rp.topMargin=dp(6);
   box.addView(row,rp);
  }
  dialog.show();
 }
 void changeSize(int d){
  if(format.equals("epub")){fontSize=Math.max(13,Math.min(30,fontSize+d*2));
   prefs().edit().putFloat("fontSize",fontSize).apply();showEpubContinuous(chapter);}
  else if(pageView!=null){
   // Textbook zoom paths only: continuous focus zoom / single reset
   if(continuous)pageView.zoomContinuous(d>0?1.25f:0.8f,
    pageView.getWidth()/2f,pageView.getHeight()/2f);
   else if(d<0)pageView.resetZoom(); // A- = fit width
   else Toast.makeText(this,t("Pinch or double-tap to zoom","জুম করতে পিঞ্চ বা ডাবল-ট্যাপ করুন"),Toast.LENGTH_SHORT).show();
  }
 }
 void share(){
  if(format.equals("pdf")){sharePage();return;}
  try{
   String text=title+" — "+author+"\n"+
    (chapterTitles.size()>chapter?chapterTitles.get(chapter):"")+"\n\n"+
    (chapters.size()>chapter?chapters.get(chapter).substring(0,Math.min(500,chapters.get(chapter).length())):"");
   Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");
   i.putExtra(Intent.EXTRA_SUBJECT,title);i.putExtra(Intent.EXTRA_TEXT,text);
   startActivity(Intent.createChooser(i,t("Share","শেয়ার")));
  }catch(Exception e){Toast.makeText(this,t("Share failed","শেয়ার হয়নি"),Toast.LENGTH_SHORT).show();}
 }
 /** Textbook share-page-as-image (ported, Elite authority/prefs). */
 void sharePage(){
  final int p=page;
  Toast.makeText(this,t("Preparing image…","ছবি তৈরি হচ্ছে…"),Toast.LENGTH_SHORT).show();
  renderExec.execute(()->{
   try{
    Bitmap bm=renderPage(p,1600);
    if(bm==null)throw new Exception("render");
    Bitmap out=bm.copy(Bitmap.Config.ARGB_8888,true);
    Canvas canvas=new Canvas(out);
    Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
    RectF r=new RectF(0,0,out.getWidth(),out.getHeight());
    for(Logic.Stroke st:Logic.decodeStrokes(prefs().getString("hl:"+id+":"+p,""))){
     if(st.pts.isEmpty())continue;
     paint.setColor(st.color);
     paint.setStrokeWidth(Math.max(3f,st.width*r.width()));
     Path path=new Path();
     path.moveTo(st.pts.get(0)[0]*r.width(),st.pts.get(0)[1]*r.height());
     for(int i=1;i<st.pts.size();i++)
      path.lineTo(st.pts.get(i)[0]*r.width(),st.pts.get(i)[1]*r.height());
     canvas.drawPath(path,paint);}
    File dir=new File(getCacheDir(),"shared");dir.mkdirs();
    String name="page_"+(p+1)+"_"+System.currentTimeMillis()+".jpg";
    File f=new File(dir,name);
    try(FileOutputStream fos=new FileOutputStream(f)){
     out.compress(Bitmap.CompressFormat.JPEG,92,fos);}
    Uri uri=Uri.parse("content://com.elitebook.reader.share/"+name);
    runOnUiThread(()->{
     Intent send=new Intent(Intent.ACTION_SEND);
     send.setType("image/jpeg");
     send.putExtra(Intent.EXTRA_STREAM,uri);
     send.putExtra(Intent.EXTRA_TEXT,title+" • "+t("Page ","পৃষ্ঠা ")+(p+1));
     send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
     try{startActivity(Intent.createChooser(send,t("Share page","পৃষ্ঠা শেয়ার করুন")));}
     catch(Exception e){Toast.makeText(this,t("No app to share with","শেয়ার করার অ্যাপ নেই"),Toast.LENGTH_SHORT).show();}});
   }catch(Exception e){
    runOnUiThread(()->Toast.makeText(this,t("Could not share this page","পৃষ্ঠা শেয়ার করা যায়নি"),Toast.LENGTH_SHORT).show());}
  });
 }
 void step(int d){
  if(format.equals("pdf"))goTo(page+d);
  else scrollToChapter(chapter+d,true);
 }
 // ================= PDF — Textbook ReaderActivity wiring (ported) =================
 void openPdf(){
  pageView=new PageView(this);
  pageView.night=night;pageView.paperMode=paperMode;
  pageView.fitWidth=prefs().getBoolean("fitWidth",true);
  pageView.listener=new PageView.Listener(){
   public void onSwipe(int dir){goTo(page+dir);}
   public void onTapCenter(){toggleChrome();}
   public void onScrollPosition(){
    float pos=pageView.continuousPosition();
    maybeHideChrome(pos);scheduleSavePosition();}
   public void onStrokesChanged(){saveStrokesFor(page);}
   public void onPageChanged(int p){
    if(p!=page){page=p;updatePdfLabels();
     prefs().edit().putInt("page_"+id,page).apply();}}
   public void onNeedPages(int center){renderWindow(center);}
   public void onStrokesChangedFor(int p){saveStrokesFor(p);}
  };
  pageView.topPad=statusInset+dp(72);
  content.addView(pageView,0,new FrameLayout.LayoutParams(-1,-1));
  pageBubble.bringToFront();if(loadingView!=null)loadingView.bringToFront();
  bar.bringToFront();penBar.bringToFront();
  // v1.0.4 fast open: renderer + first page off the UI thread,
  // current page rendered first, spinner until it is on screen.
  new Thread(()->{
   try{
    fd=ParcelFileDescriptor.open(new File(path),ParcelFileDescriptor.MODE_READ_ONLY);
    renderer=new PdfRenderer(fd);
    pageCount=renderer.getPageCount();
    page=Logic.clampPage(page,pageCount);
    try(PdfRenderer.Page first=renderer.openPage(0)){
     pageAspect=(float)first.getHeight()/Math.max(1,first.getWidth());
    }catch(Exception ignored){}
    runOnUiThread(()->{
     if(isFinishing())return;
     restoring=true;
     if(continuous){
      pageView.setContinuous(true,pageCount,pageAspect,page);
      float pos=prefs().getFloat("pos_"+id,-1f);
      if(pos>=0)pageView.restoreContinuousPosition(pos);
      updatePdfLabels();renderWindow(page);
     }else render();
     new Thread(()->{loadAllStrokes();
      runOnUiThread(()->{if(pageView!=null)pageView.refreshStrokes();});}).start();
     uiHandler.postDelayed(()->{restoring=false;lastScrollPos=-1;},600);
    });
   }catch(Exception e){
    runOnUiThread(()->{
     Toast.makeText(this,t("Could not open this book. Please download again.","বইটি খোলা যায়নি। আবার ডাউনলোড করুন।"),Toast.LENGTH_LONG).show();
     finish();});}
  }).start();
 }
 void goTo(int p){
  int np=Logic.clampPage(p,pageCount);
  if(continuous){
   page=np;pageView.scrollToPage(np);updatePdfLabels();saveExactPosition();
   return;}
  if(np==page&&currentBitmap!=null)return;
  page=np;render();
 }
 void renderWindow(int center){
  if(!continuous||renderer==null)return;
  pageView.evictOutside(center);
  final int w=Math.min(1400,Math.max(700,
   (int)(getResources().getDisplayMetrics().widthPixels*1.35f)));
  int[] order={center,center+1,center-1};
  for(int p:order){if(p<0||p>pageCount-1)continue;
   if(pageView.bitmaps.containsKey(p))continue;
   final int fp=p;
   renderExec.execute(()->{
    Bitmap bm=renderPage(fp,w);
    if(bm!=null)runOnUiThread(()->{
     if(continuous&&Math.abs(fp-page)<=2){pageView.setPageBitmap(fp,bm);
      if(fp==page)hideLoading();}});});}
 }
 void updatePdfLabels(){
  pageTv.setText(t("Page ","পৃষ্ঠা ")+(page+1)+t(" of "," / ")+pageCount);
  pageBubble.setText((page+1)+"\n/ "+pageCount);
  saveProgress(Logic.progressPercent(page,pageCount));
  updateBookmarkIcon();
 }
 Bitmap renderPage(int p,int targetW){
  synchronized(renderLock){
   try(PdfRenderer.Page pg=renderer.openPage(p)){
    int w=Math.max(120,targetW);
    int h=(int)(w*(float)pg.getHeight()/Math.max(1,pg.getWidth()));
    Bitmap bm=Bitmap.createBitmap(w,Math.min(h,3200),Bitmap.Config.ARGB_8888);
    bm.eraseColor(Color.WHITE);
    pg.render(bm,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
    return bm;
   }catch(Exception e){return null;}}
 }
 void render(){
  if(renderer==null)return;
  int w=Math.min(1700,Math.max(800,
   (int)(getResources().getDisplayMetrics().widthPixels*1.6f)));
  Bitmap bm=renderPage(page,w);
  if(bm==null){Toast.makeText(this,t("Page could not be shown","পৃষ্ঠা দেখানো যায়নি"),Toast.LENGTH_SHORT).show();return;}
  currentBitmap=bm;hideLoading();
  pageView.setBitmap(bm); // Textbook: resetZoom -> fit-width
  pageView.setStrokes(Logic.decodeStrokes(prefs().getString("hl:"+id+":"+page,"")));
  pageView.strokesMap.put(page,new ArrayList<>(pageView.strokes));
  updatePdfLabels();
  prefs().edit().putInt("page_"+id,page).apply();
 }
 void setContinuousMode(boolean on){
  continuous=on;
  prefs().edit().putBoolean("continuous",on).apply();
  loadAllStrokes();
  if(on){
   pageView.setContinuous(true,pageCount,pageAspect,page);
   updatePdfLabels();renderWindow(page);
   Toast.makeText(this,t("Continuous scrolling on","টানা স্ক্রল চালু"),Toast.LENGTH_SHORT).show();
  }else{
   pageView.setContinuous(false,pageCount,pageAspect,page);
   pageView.bitmaps.clear();render();
   Toast.makeText(this,t("Single page mode","এক পৃষ্ঠা মোড"),Toast.LENGTH_SHORT).show();}
 }
 void saveStrokesFor(int p){
  List<Logic.Stroke> list=continuous?pageView.strokesMap.get(p):pageView.strokes;
  String enc=Logic.encodeStrokes(list==null?new ArrayList<Logic.Stroke>():list);
  SharedPreferences.Editor e=prefs().edit();
  String key="hl:"+id+":"+p;
  if(enc.isEmpty())e.remove(key);else e.putString(key,enc);
  e.apply();
 }
 void loadAllStrokes(){
  pageView.strokesMap.clear();
  String prefix="hl:"+id+":";
  boolean any=false;
  for(Map.Entry<String,?> e:prefs().getAll().entrySet()){
   if(!e.getKey().startsWith(prefix))continue;
   try{int p=Integer.parseInt(e.getKey().substring(prefix.length()));
    pageView.strokesMap.put(p,Logic.decodeStrokes(String.valueOf(e.getValue())));any=true;
   }catch(Exception ignored){}}
  if(!any)migrateOldStrokes();
 }
 /** Elite v1.0.0-1.0.2 highlights: hl_<id> segments
  *  page,x1,y1,x2,y2,strokeId,colorIdx -> Textbook Logic.Stroke per page. */
 void migrateOldStrokes(){
  String s=prefs().getString("hl_"+id,"");
  if(s.isEmpty())return;
  int[] cols={0x66FFEB3B,0x664ADE80,0x66F472B6,0x6660A5FA,0x66FB923C};
  Map<String,Logic.Stroke> byKey=new HashMap<>();
  for(String part:s.split(";")){
   if(part.isEmpty())continue;String[]a=part.split(",");
   if(a.length<5)continue;
   try{
    int pg=Integer.parseInt(a[0]);
    float x1=Float.parseFloat(a[1]),y1=Float.parseFloat(a[2]),
          x2=Float.parseFloat(a[3]),y2=Float.parseFloat(a[4]);
    String sid=a.length>5?a[5]:"0";
    int ci=a.length>6?Integer.parseInt(a[6]):0;
    String k=pg+"|"+sid+"|"+ci;
    Logic.Stroke st=byKey.get(k);
    if(st==null){st=new Logic.Stroke(cols[Math.abs(ci)%cols.length],0.035f);
     st.pts.add(new float[]{x1,y1});byKey.put(k,st);
     if(!pageView.strokesMap.containsKey(pg))
      pageView.strokesMap.put(pg,new ArrayList<Logic.Stroke>());
     pageView.strokesMap.get(pg).add(st);}
    st.pts.add(new float[]{x2,y2});
   }catch(Exception ignored){}}
  for(Map.Entry<Integer,List<Logic.Stroke>> e:pageView.strokesMap.entrySet())
   saveStrokesFor(e.getKey());
 }
 // ================= EPUB — continuous chapters =================
 void openEpub(){
  scroll=new ScrollView(this);
  content.addView(scroll,0,new FrameLayout.LayoutParams(-1,-1));
  pageBubble.bringToFront();
  scroll.setBackgroundColor(night?0xFF111827:(paperMode?0xFFFFFBEB:0xFFFFFFFF));
  new Thread(()->{try{
   if(loadEpubCache()){runOnUiThread(this::epubReady);return;}
   ZipFile zip=new ZipFile(path);
   String container=readEntry(zip,"META-INF/container.xml");
   String opfPath=between(container,"full-path=\"","\"");
   String opf=readEntry(zip,opfPath);
   String base=opfPath.contains("/")?opfPath.substring(0,opfPath.lastIndexOf('/')+1):"";
   Map<String,String>items=new HashMap<>();
   for(String item:opf.split("<item ")){String iid=between(item,"id=\"","\"");String href=between(item,"href=\"","\"");
    if(iid!=null&&href!=null)items.put(iid,href);}
   String spine=opf.contains("<spine")?opf.substring(opf.indexOf("<spine")):"";
   for(String ref:spine.split("<itemref ")){String idref=between(ref,"idref=\"","\"");
    if(idref==null||!items.containsKey(idref))continue;
    String href=java.net.URLDecoder.decode(items.get(idref),"UTF-8");
    String entry=base+href;if(zip.getEntry(entry)==null)entry=href;
    if(zip.getEntry(entry)==null)continue;
    String html=readEntry(zip,entry);
    String text=cleanEpubText(htmlToText(html));
    if(text.trim().length()<40)continue;
    if(chapters.isEmpty()&&isFrontMatter(text))continue; // title/export page
    chapters.add(text);
    String ttl=between(html,"<title>","</title>");
    if(ttl==null||ttl.trim().isEmpty()){String first=text.trim().split("\n")[0];
     ttl=first.length()>60?first.substring(0,60):first;}
    chapterTitles.add(cleanEpubText(Html.fromHtml(ttl).toString().trim()));}
   zip.close();saveEpubCache();
   runOnUiThread(this::epubReady);
  }catch(Exception e){runOnUiThread(()->{Toast.makeText(this,"Cannot open EPUB",Toast.LENGTH_LONG).show();finish();});}}).start();
 }
 void epubReady(){
  if(chapters.isEmpty()){Toast.makeText(this,"Cannot read EPUB",Toast.LENGTH_LONG).show();finish();return;}
  chapter=Math.max(0,Math.min(chapters.size()-1,chapter));
  float pos=prefs().getFloat("pos_"+id,-1f);
  if(pos>=0){chapter=Math.max(0,Math.min(chapters.size()-1,(int)pos));
   resumeFrac=Math.max(0f,Math.min(0.999f,pos-(int)pos));}
  restoring=true;
  showEpubContinuous(chapter,resumeFrac);updateBookmarkIcon();hideLoading();
  uiHandler.postDelayed(()->{restoring=false;lastScrollPos=-1;},600);
 }
 // v1.0.4 parsed-EPUB cache: second open skips zip+HTML parsing.
 File epubCacheFile(){
  File d=new File(getCacheDir(),"epub");d.mkdirs();
  File f=new File(path);
  return new File(d,id+"_"+f.length()+"_"+f.lastModified()+".cache");}
 boolean loadEpubCache(){
  try{File cf=epubCacheFile();if(!cf.exists()||cf.length()<10)return false;
   String all=new String(java.nio.file.Files.readAllBytes(cf.toPath()),"UTF-8");
   for(String part:all.split("\u0002",-1)){
    int i=part.indexOf('\u0001');if(i<0)continue;
    chapterTitles.add(part.substring(0,i));chapters.add(part.substring(i+1));}
   return !chapters.isEmpty();
  }catch(Exception e){chapters.clear();chapterTitles.clear();return false;}}
 void saveEpubCache(){
  try{StringBuilder sb=new StringBuilder();
   for(int i=0;i<chapters.size();i++){
    if(i>0)sb.append('\u0002');
    sb.append(chapterTitles.size()>i?chapterTitles.get(i):"").append('\u0001').append(chapters.get(i));}
   java.nio.file.Files.write(epubCacheFile().toPath(),sb.toString().getBytes("UTF-8"));
  }catch(Exception ignored){}}
 /** Strip OBJ placeholders + Wikisource export clutter (Mohammad screenshot:
  *  গল্পগুচ্ছ title page showed an OBJ box and export-date line). */
 static String cleanEpubText(String s){
  if(s==null)return "";
  String out=s.replace("\uFFFC","")                 // Html.fromHtml <img> placeholder
   .replaceAll("(?i)\\[\\s*OBJ\\s*\\]","")
   .replaceAll("(?m)^.*উইকিসংকলন থেকে রপ্তানিকৃত.*$","")
   .replaceAll("(?mi)^.*exported from Wikisource.*$","")
   .replaceAll("(?mi)^.*retrieved from Wikisource.*$","");
  return out.replaceAll("[ \\t]{2,}"," ").replaceAll("\n{3,}","\n\n").trim();
 }
 boolean isFrontMatter(String text){
  String[] lines=text.split("\n");int real=0;
  for(String ln:lines){String l=ln.trim();if(l.isEmpty())continue;real++;
   if(l.equals(title)||l.equals(author))continue;
   if(title!=null&&l.contains(title)&&l.length()<title.length()+30)continue;
   if(author!=null&&!author.isEmpty()&&l.contains(author)&&l.length()<author.length()+30)continue;
   return false;}
  return real>0&&real<=6;
 }
 String readEntry(ZipFile zip,String name)throws Exception{
  ZipEntry e=zip.getEntry(name);if(e==null)return "";
  InputStream in=zip.getInputStream(e);ByteArrayOutputStream out=new ByteArrayOutputStream();
  byte[]buf=new byte[16384];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);in.close();
  return out.toString("UTF-8");}
 String between(String s,String a,String b){if(s==null)return null;int i=s.indexOf(a);if(i<0)return null;
  i+=a.length();int j=s.indexOf(b,i);return j<0?null:s.substring(i,j);}
 String htmlToText(String html){
  String h=html.replaceAll("(?is)<script.*?</script>","").replaceAll("(?is)<style.*?</style>","");
  h=h.replaceAll("(?i)</p>|</div>|</h[1-6]>|<br[^>]*>","\n\n");
  return Html.fromHtml(h).toString().replaceAll("\n{3,}","\n\n").trim();}
 /** v1.0.4 lazy window: only chapters near the resume point are laid
  *  out on open (was: all 75 chapters measured before first paint).
  *  Window expands as the reader scrolls; reading still flows chapter
  *  to chapter with no button. */
 void showEpubContinuous(int startChapter){showEpubContinuous(startChapter,epubFrac());}
 void showEpubContinuous(int startChapter,float frac){
  if(chapters.isEmpty()||scroll==null)return;
  chapter=Math.max(0,Math.min(chapters.size()-1,startChapter));
  resumeFrac=Math.max(0f,Math.min(0.999f,frac));
  scroll.setOnScrollChangeListener(null);scroll.removeAllViews();scroll.setFillViewport(false);
  int bg=night?0xFF111827:(paperMode?0xFFFFFBEB:0xFFFFFFFF);
  scroll.setBackgroundColor(bg);
  epubCol=new LinearLayout(this);epubCol.setOrientation(LinearLayout.VERTICAL);
  epubCol.setBackgroundColor(bg);epubCol.setPadding(0,statusInset+dp(72),0,dp(40));
  chapterViews=new HashMap<>();
  loadedStart=Math.max(0,chapter-2);loadedEnd=Math.min(chapters.size()-1,chapter+6);
  for(int i=loadedStart;i<=loadedEnd;i++)epubCol.addView(chapterSection(i,bg));
  scroll.addView(epubCol,new ScrollView.LayoutParams(-1,-2));
  scroll.setOnScrollChangeListener((v,x,y,ox,oy)->{
   trackChapter();maybeHideChrome(chapter+epubFrac());scheduleSavePosition();
   maybeExpandEpub();});
  updateEpubLabels();
  scroll.post(()->restoreEpubScroll());
 }
 View chapterSection(int i,int bg){
  LinearLayout sec=new LinearLayout(this);sec.setOrientation(LinearLayout.VERTICAL);
  sec.setBackgroundColor(bg);
  String ttl=chapterTitles.size()>i?chapterTitles.get(i):"";
  String body=chapters.get(i);
  if(!ttl.isEmpty()&&!body.startsWith(ttl)){
   TextView head=tv(ttl,fontSize+3,night?0xFFFFFFFF:0xFF111827,true);
   head.setPadding(dp(20),dp(22),dp(20),dp(4));sec.addView(head);}
  TextView tv=new TextView(this);tv.setText(body);tv.setTextSize(fontSize);
  tv.setLineSpacing(0,1.45f);tv.setPadding(dp(20),dp(10),dp(20),dp(26));
  tv.setTextColor(night?0xFFF3F4F6:0xFF1F2937);tv.setBackgroundColor(bg);
  attachTapEdge(tv);sec.addView(tv);
  if(i<chapters.size()-1){
   View div=new View(this);div.setBackgroundColor(night?0xFF374151:0xFFE5E7EB);
   LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,dp(1));
   dlp.setMargins(dp(20),dp(4),dp(20),dp(4));sec.addView(div,dlp);}
  chapterViews.put(i,sec);
  return sec;
 }
 void restoreEpubScroll(){
  View sec=chapterViews.get(chapter);if(sec==null||scroll==null)return;
  // wait for real layout, then land at chapter + exact fraction
  sec.post(()->{
   int y=Math.max(0,sec.getTop()+(int)(resumeFrac*sec.getHeight())-dp(4));
   scroll.scrollTo(0,y);trackChapter();});
 }
 void maybeExpandEpub(){
  if(expanding||epubCol==null)return;
  int y=scroll.getScrollY(),vh=scroll.getHeight();
  int colH=epubCol.getHeight();
  if(loadedEnd<chapters.size()-1&&y+vh>colH-vh*1.5f){
   expanding=true;int bg=night?0xFF111827:(paperMode?0xFFFFFBEB:0xFFFFFFFF);
   int to=Math.min(chapters.size()-1,loadedEnd+6);
   for(int i=loadedEnd+1;i<=to;i++)epubCol.addView(chapterSection(i,bg));
   loadedEnd=to;expanding=false;
  }else if(loadedStart>0&&y<vh*1.5f){
   expanding=true;int bg=night?0xFF111827:(paperMode?0xFFFFFBEB:0xFFFFFFFF);
   int from=Math.max(0,loadedStart-6);
   int beforeH=colH;
   for(int i=loadedStart-1;i>=from;i--)epubCol.addView(chapterSection(i,bg),0);
   loadedStart=from;
   epubCol.post(()->{int added=epubCol.getHeight()-beforeH;
    if(added>0)scroll.scrollTo(0,scroll.getScrollY()+added);expanding=false;});
  }
 }
 void attachTapEdge(View v){
  final float[] down=new float[3];
  v.setOnTouchListener((view,ev)->{
   if(ev.getAction()==MotionEvent.ACTION_DOWN){down[0]=ev.getX();down[1]=ev.getY();down[2]=System.currentTimeMillis();}
   else if(ev.getAction()==MotionEvent.ACTION_UP){
    float moved=(float)Math.hypot(ev.getX()-down[0],ev.getY()-down[1]);
    if(moved<24*getResources().getDisplayMetrics().density&&System.currentTimeMillis()-down[2]<350){
     float fx=ev.getX()/Math.max(1,view.getWidth());
     if(fx>0.82f)step(1);else if(fx<0.18f)step(-1);else toggleChrome();}}
   return false;});
 }
 void trackChapter(){
  if(chapterViews.isEmpty()||scroll==null)return;
  int y=scroll.getScrollY(),vh=scroll.getHeight(),cur=chapter;
  for(int i=loadedStart;i<=loadedEnd;i++){
   View sec=chapterViews.get(i);if(sec==null)continue;
   if(sec.getTop()<=y+vh*0.35f)cur=i;else break;}
  if(cur!=chapter){chapter=cur;resumeFrac=epubFrac();updateEpubLabels();}
 }
 void updateEpubLabels(){
  if(chapters.isEmpty())return;
  pageTv.setText(t("Chapter ","অধ্যায় ")+(chapter+1)+" / "+chapters.size());
  pageBubble.setText((chapter+1)+"\n/ "+chapters.size());
  saveProgress((chapter+1)*100/chapters.size());
  updateBookmarkIcon();
 }
 void scrollToChapter(int idx,boolean smooth){
  if(chapters.isEmpty())return;
  int target=Math.max(0,Math.min(chapters.size()-1,idx));
  if(target<loadedStart||target>loadedEnd){showEpubContinuous(target,0f);return;}
  chapter=target;resumeFrac=0;updateEpubLabels();saveExactPosition();
  View sec=chapterViews.get(chapter);if(scroll==null||sec==null)return;
  scroll.post(()->{
   int y=Math.max(0,sec.getTop()-dp(4));
   if(smooth)scroll.smoothScrollTo(0,y);else scroll.scrollTo(0,y);});
 }
 // ---- lifecycle (Textbook back + Elite reading time) ----
 void registerPredictiveBack(){
  if(Build.VERSION.SDK_INT>=33){
   getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
    ()->onBackPressed());}
 }
 public void onBackPressed(){
  if(penBar!=null&&penBar.getVisibility()==View.VISIBLE){togglePen();return;}
  finish();
 }
 public void onConfigurationChanged(android.content.res.Configuration c){
  super.onConfigurationChanged(c);
  if(format.equals("pdf")&&renderer!=null){
   if(continuous){pageView.scrollToPage(page);updatePdfLabels();}
   else render();}
  else if(format.equals("epub")&&!chapters.isEmpty())showEpubContinuous(chapter);
 }
 protected void onResume(){super.onResume();resumeAt=System.currentTimeMillis();}
 protected void onPause(){super.onPause();saveExactPosition();
  if(resumeAt>0)Store.addReadingSeconds(this,(System.currentTimeMillis()-resumeAt)/1000);
  resumeAt=0;}
 protected void onDestroy(){saveExactPosition();super.onDestroy();
  if(savePosTask!=null)uiHandler.removeCallbacks(savePosTask);
  renderExec.shutdownNow();
  synchronized(renderLock){try{if(renderer!=null)renderer.close();}catch(Exception ignored){}
   try{if(fd!=null)fd.close();}catch(Exception ignored){}}}
}
