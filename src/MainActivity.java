package io.github.krotname.splittimezone;

import android.app.*;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.LocaleList;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;

/** View state belongs to Android. Only committed settings go to private storage. */
public final class MainActivity extends Activity implements Control.Listener {
    private final List<Button> actions = new ArrayList<>();
    private boolean ru, dark;
    private int surface, ink, faint, accent, tint, paper;
    private TextView status, detail;
    private EditText domains,connectionPort;
    private Switch mode;
    private String tr(String en,String other) { return ru ? other : en; }
    private int px(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams wrap() { return new LinearLayout.LayoutParams(-1,-2); }

    @Override public void onCreate(Bundle state) {
        Configuration cfg = getResources().getConfiguration();
        ru = cfg.getLocales().get(0).getLanguage().equals("ru");
        int theme = getPreferences(0).getInt("theme",0);
        dark = theme==2 || (theme==0 && cfg.isNightModeActive());
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        surface = dark ? 0xff0d1d21 : 0xfff2f6f6;
        paper   = dark ? 0xff172c30 : 0xffffffff;
        ink     = dark ? 0xffecf7f5 : 0xff102f34;
        faint   = dark ? 0xffb3cdcb : 0xff465f63;
        accent  = dark ? 0xff80e6cc : 0xff0c6055;
        tint    = dark ? 0xff21443f : 0xffdff3ed;
        Window win = getWindow();
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN |
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        win.setDecorFitsSystemWindows(false);
        final float scale=cfg.fontScale;
        FrameLayout root=new FrameLayout(this) {
            @Override protected void onMeasure(int w,int h) {
                int width=MeasureSpec.getSize(w)-getPaddingLeft()-getPaddingRight();
                int height=MeasureSpec.getSize(h)-getPaddingTop()-getPaddingBottom();
                boolean editor=current==RULES || current==TEST || current==SERVICE;
                boolean tiny=height<px(340) || (ime && editor && height<px(460));
                boolean compact=height<px(615) || (scale>1.25 && height<px(710));
                boolean narrow=width<px(375) || scale>1.2f;
                navigation.setVisibility((ime && editor) || current>SETTINGS ? GONE : VISIBLE);
                top.setVisibility(ime && editor && height<px(285)?GONE:VISIBLE);
                boolean tight=height<px(420);
                banner.setVisibility(height<px(348)?GONE:VISIBLE);
                if(banner.getOrientation()!=(tight?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL)) {
                    banner.setOrientation(tight?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
                    for(int j=0;j<2;j++) {
                        LinearLayout.LayoutParams cell=tight?new LinearLayout.LayoutParams(0,-1,1):grow();
                        if(tight && j>0)cell.setMarginStart(px(8));
                        cell.topMargin=px(6);
                        banner.getChildAt(j).setLayoutParams(cell);
                    }
                }
                badge.setVisibility(narrow||tiny?GONE:VISIBLE);
                hints.setVisibility(compact || ime ? GONE:VISIBLE);
                for(View v:optional) v.setVisibility(compact?GONE:VISIBLE);
                for(int i=0;i<tabs.length;i++) {
                    Button b=tabs[i];
                    boolean symbolOnly=compact || scale>1.45f || width<px(320);
                    String caption=symbolOnly?"":titles[i];
                    if(!caption.contentEquals(b.getText())) b.setText(caption);
                }

                super.onMeasure(w,h);
            }
        };
        root.setBackgroundColor(surface);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            int margin=Math.max(0,(v.getWidth()-i.left-i.right-px(640))/2);
            ime=insets.isVisible(WindowInsets.Type.ime());
            v.setPadding(i.left+margin,i.top,i.right+margin,i.bottom);
            v.requestLayout();
            return WindowInsets.CONSUMED;
        });
        LinearLayout content=column();
        content.setFocusableInTouchMode(true);
        content.setPadding(px(14),0,px(14),px(4));
        root.addView(content,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        titles=new String[]{tr("Home","Обзор"),tr("Rules","Правила"),tr("Service","Служба"),
                tr("Settings","Опции"),tr("Details","Подробности"),tr("Test domain","Проверка домена"),
                tr("Preview","Просмотр"),tr("About","О приложении")};
        top=row(content);
        back=icon(top,Mark.BACK,tr("Back","Назад"),v->goBack());
        logo=new ImageView(this);
        logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        top.addView(logo,new LinearLayout.LayoutParams(px(34),px(34)));
        heading=fit(top,"SplitTimeZone",22,ink,true,1);
        heading.setPadding(px(10),0,px(4),0);
        heading.setLayoutParams(new LinearLayout.LayoutParams(0,px(52),1));
        badge=fit(top,"Root",14,accent,true,1);
        badge.setText(rootMode()?"Root":"Wi-Fi ADB");
        badge.setLayoutParams(new LinearLayout.LayoutParams(-2,px(44)));
        Button refresh=icon(top,Mark.REFRESH,tr("Refresh status","Обновить статус"),v->command("status",""));
        actions.add(refresh);
        stage=new FrameLayout(this);
        content.addView(stage,grow());
        for(int i=0;i<pages.length;i++){
            pages[i]=column();
            pages[i].setPadding(0,px(4),0,px(6));
            stage.addView(pages[i],new FrameLayout.LayoutParams(-1,-1));
        }
        dashboard();
        editor();
        service();
        settings();
        pages[DETAIL].addView(details=new Pages(),grow());
        pages[PREVIEW].addView(preview=new Pages(),grow());
        navigation=row(content);
        navigation.setBackground(panel(paper));
        for(int i=0;i<tabs.length;i++){
            final int which=i;
            Button tab=icon(navigation,i,titles[i],v->display(which));
            tab.setLayoutParams(new LinearLayout.LayoutParams(0,px(62),1));
            tab.setSingleLine();
            tab.setIncludeFontPadding(false);
            tab.setTextSize(12);
            tab.setPadding(0,px(6),0,px(6));
            tabs[i]=tab;
        }
        setContentView(root);
        // Samsung needs an installed decor before accessing the system bar controller.
        WindowInsetsController controller=win.getInsetsController();
        if(controller!=null){
            int bars=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(dark?0:bars,bars);
        }
        display(state==null ? HOME:state.getInt("page",HOME));
        if(state!=null) {
            preview.set(state.getString("preview",""));
        }
        refreshOnStart=state==null || android.os.Process.myPid()!=state.getInt("process");
    }

    private static final int HOME=0,RULES=1,SERVICE=2,SETTINGS=3,DETAIL=4,TEST=5,PREVIEW=6,ABOUT=7;
    private final LinearLayout[] pages=new LinearLayout[8];
    private final Button[] tabs=new Button[4];
    private final List<View> optional=new ArrayList<>();
    private LinearLayout navigation,top,banner;
    private FrameLayout stage;
    private Pages details,preview;
    private Button back;
    private TextView heading,badge,hints,testResult,deviceZone,exitZone;
    private ImageView logo;
    private String[] titles;
    private boolean ime,rootRunning;
    private int current=-1;
    private final android.window.OnBackInvokedCallback callback=this::goBack;

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("process",android.os.Process.myPid());
        out.putInt("page",current);
        out.putString("preview",preview.body);
    }
    private void goBack(){display(current==TEST||current==PREVIEW?RULES:current==ABOUT?SETTINGS:HOME);}
    private void display(int index){
        if(index<0||index>=pages.length) index=HOME;
        if(current>=0 && current!=index) {
            View focus=getCurrentFocus();
            if(focus!=null) focus.clearFocus();
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(stage.getWindowToken(),0);
        }
        if(current<=HOME && index>HOME)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,callback);
        if(current>HOME && index==HOME) getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(callback);
        current=index;
        for(int i=0;i<pages.length;i++)pages[i].setVisibility(i==index?View.VISIBLE:View.GONE);
        for(int i=0;i<tabs.length;i++){
            Button b=tabs[i];
            b.setSelected(i==index);
            int color=i==index?accent:faint;
            b.setTextColor(color);
            b.setBackground(ripple(i==index?tint:paper));
            b.setCompoundDrawablesWithIntrinsicBounds(null,new Mark(i,color,px(23)),null,null);
            b.setCompoundDrawablePadding(px(3));
        }
        heading.setText(index==HOME?"SplitTimeZone":titles[index]);
        logo.setVisibility(index==HOME?View.VISIBLE:View.GONE);
        back.setVisibility(index==HOME?View.GONE:View.VISIBLE);
        stage.setAccessibilityPaneTitle(titles[index]);
        stage.requestLayout();
    }

    private void dashboard(){
        LinearLayout home=pages[HOME];
        LinearLayout card=block(home,false);
        LinearLayout ss=row(card);
        status=fit(ss,"",20,ink,true,3);
        status.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        icon(ss,Mark.INFO,titles[DETAIL],v->display(DETAIL));
        hints=fit(card,tr("Only while Chrome is visible on home Wi-Fi.",
                "Только в домашней сети, пока Chrome на экране."),14,faint,false,3);
        banner=column();
        home.addView(banner,grow());
        banner.setGravity(Gravity.CENTER_VERTICAL);
        deviceZone=zoneLine(banner,Mark.PHONE,"Android",true);
        exitZone=zoneLine(banner,Mark.GLOBE,tr("Last exit","Последний выход"),false);
        LinearLayout controls=row(home);
        controls.setPadding(0,px(8),0,px(2));
        action(controls,Mark.START,tr("Resume","Включить"),true,v->{
            if(!rootMode()&&!getPreferences(0).getBoolean("paired",false))display(SERVICE);
            command("resume","");
        });
        divider(controls);
        action(controls,Mark.STOP,tr("Stop","Стоп"),false,v->{
            if(rootMode())new AlertDialog.Builder(this)
                .setMessage(tr("Stop the service and remove automatic startup?","Остановить службу и убрать автозапуск?"))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Stop","Остановить"),(d,i)->command("disable","")).show();
            else command("disable","");
        });
        detail=new TextView(this);
    }
    private TextClock lastClock;
    private TextView noClock;

    private TextView zoneLine(LinearLayout group,int mark,String name,boolean local) {
        LinearLayout row=block(group,true);
        row.setBackground(panel(local?paper:tint));
        ((LinearLayout.LayoutParams)row.getLayoutParams()).topMargin=px(8);
        row.setPadding(px(18),0,px(18),0);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView key=fit(row,name,15,accent,true,1);
        key.setCompoundDrawablesWithIntrinsicBounds(new Mark(mark,accent,px(21)),null,null,null);
        key.setCompoundDrawablePadding(px(7));
        FrameLayout dial=new FrameLayout(this);
        row.addView(dial,new LinearLayout.LayoutParams(-1,px(80)));
        optional.add(dial);
        TextClock clock=new TextClock(this);
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(ink);
        clock.setTypeface(Typeface.DEFAULT_BOLD);
        clock.setGravity(Gravity.CENTER_VERTICAL);
        clock.setIncludeFontPadding(false);
        clock.setFontFeatureSettings("tnum");
        auto(clock,54);
        dial.addView(clock,new FrameLayout.LayoutParams(-1,-1));
        if(!local) {
            lastClock=clock;
            noClock=new TextView(this);
            noClock.setGravity(Gravity.CENTER_VERTICAL);
            noClock.setText("—");
            noClock.setTextSize(40);
            noClock.setTextColor(faint);
            dial.addView(noClock,new FrameLayout.LayoutParams(-1,-1));
        }
        return fit(row,"—",17,ink,false,1);
    }

    private void editor(){
        LinearLayout list=pages[RULES];
        LinearLayout box=block(list,true);
        TextView caption=fit(box,tr("Proxied domains","Домены за прокси"),19,ink,true,1);
        caption.setLabelFor(102);
        optional.add(caption);
        optional.add(fit(box,tr("One per line. Subdomains share the same exit.",
                "По одному на строку. Поддомены используют тот же выход."),14,faint,false,3));
        domains=new EditText(this);
        domains.setId(102);
        domains.setHint("example.org");
        domains.setGravity(Gravity.TOP);
        domains.setTextSize(16);
        domains.setTextColor(ink);
        domains.setHintTextColor(faint);
        domains.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        domains.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8193)});
        domains.setText(getPreferences(0).getString("domains",""));
        domains.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        box.addView(domains,grow());
        LinearLayout tools=row(list);
        tools.setPadding(0,px(8),0,0);
        actions.add(icon(tools,Mark.SEARCH,titles[TEST],v->{testResult.setText("");display(TEST);}));
        actions.add(icon(tools,Mark.PREVIEW,tr("Preview exit A as JSON","Показать JSON выхода A"),v->{
            try {
                preview.set(RoutePolicy.singleExitProfile(Domains.parse(domains.getText().toString())));
                display(PREVIEW);
            }catch(IllegalArgumentException invalid){
                domains.setError(tr("Check the domain list","Проверьте список доменов"));
            }
        }));
        action(tools,Mark.WIFI,tr("Use this Wi-Fi","Запомнить Wi-Fi"),true,v->configure());
        LinearLayout test=block(pages[TEST],true);
        test.setGravity(Gravity.CENTER_VERTICAL);
        optional.add(fit(test,tr("Try a draft rule offline","Проверка черновика без сети"),18,ink,true,2));
        EditText sample=new EditText(this);
        sample.setHint("calendar.example.org");
        sample.setSingleLine(true);
        sample.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        sample.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        sample.setSaveEnabled(false);
        sample.setTextColor(ink);
        sample.setHintTextColor(faint);
        test.addView(sample,wrap());
        testResult=fit(test,"",16,accent,true,3);
        testResult.setLayoutParams(grow());
        testResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        sample.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){testResult.setText("");}
            public void afterTextChanged(android.text.Editable s){}
        });
        action(row(pages[TEST]),Mark.SEARCH,tr("Check draft","Проверить"),true,v->{
            getWindow().getInsetsController().hide(WindowInsets.Type.ime());
            try{
                RoutePolicy rules=RoutePolicy.singleExit(Domains.parse(domains.getText().toString()));
                String match=rules.match(sample.getText().toString().trim());
                testResult.setText(match.isEmpty()?tr("No matching rule","Нет совпадения"):
                    tr("Matches · ","Совпадение · ")+match);
            }catch(IllegalArgumentException invalid){
                testResult.setText(tr("Check the list and the test domain","Проверьте список и тестовый домен"));
            }
        });
    }

    private void service(){
        LinearLayout service=block(pages[SERVICE],true);
        service.setGravity(Gravity.CENTER_VERTICAL);
        mode=new Switch(this);
        mode.setText("Root");
        mode.setTextColor(ink);
        mode.setChecked(rootMode());
        mode.setMinHeight(px(48));
        mode.setOnClickListener(v->{
            if(WirelessService.started || rootRunning || getPreferences(0).getBoolean("rootActive",false)){
                mode.setChecked(rootMode());display(HOME);render("stop-first",false);return;
            }
            getPreferences(0).edit().putBoolean("magisk",mode.isChecked()).apply();
            Control.clear();
            recreate();
        });
        service.addView(mode,wrap());
        if(rootMode()){
            fit(service,"Magisk / KernelSU",18,accent,true,1);
            TextView description=fit(service,tr("Resume starts the saved profile. Stop removes automatic startup. Stop before uninstalling.",
                "«Включить» запускает сохранённый профиль. «Стоп» убирает автозапуск. Перед удалением остановите службу."),16,faint,false,7);
            description.setLayoutParams(grow());
        }else{
            TextView description=fit(service,tr("Enable Wireless debugging in Android. Pair once, then save this Wi-Fi. Leave the connection port blank for discovery.",
                "Включите беспроводную отладку Android. После сопряжения сохраните сеть. Для автопоиска оставьте порт пустым."),16,faint,false,8);
            description.setLayoutParams(grow());
            connectionPort=number(service,tr("Port (auto)","Порт (авто)"),false);
            connectionPort.setSingleLine();
            action(row(pages[SERVICE]),Mark.LINK,tr("Pair phone","Сопряжение"),true,v->pairing());
        }
    }

    private void settings(){
        LinearLayout options=block(pages[SETTINGS],true);
        options.setGravity(Gravity.CENTER_VERTICAL);
        option(options,Mark.SUN,tr("Appearance","Оформление"),v->appearance());
        option(options,Mark.LANGUAGE,tr("Language","Язык")+" · EN / RU",v->language());
        option(options,Mark.INFO,titles[ABOUT],v->display(ABOUT));
        LinearLayout about=block(pages[ABOUT],true);
        TextView title=fit(about,"SplitTimeZone  "+version(),19,ink,true,1);
        optional.add(title);
        TextView info=fit(about,tr("Tab addresses stay on this device. Exit checks share the exit IP with cleanip.io, ipinfo.io and ipwho.is.",
                "Адреса вкладок остаются здесь. При проверке выхода cleanip.io, ipinfo.io и ipwho.is получают внешний IP."),16,faint,false,8);
        info.setLayoutParams(grow());
        option(about,Mark.EXTERNAL,tr("Updates","Обновления"),v->open("/releases/latest"));
        option(about,Mark.EXTERNAL,tr("Source and help","Код и справка"),v->open(ru?"/blob/main/README.ru.md":""));
    }

    private boolean refreshOnStart, checkReturn;
    private final Runnable refreshStatus=()->{
        if(rootMode()) {
            checkReturn=true;
            command("status","");
        }
    };
    private final Runnable verifyPause=()->{
        if(current==HOME && rootMode() && hasWindowFocus() && !isInMultiWindowMode())
            command("status","");
    };
    @Override protected void onStart() {
        super.onStart();
        Control.attach(this);
        if(refreshOnStart && rootMode()) {
            // The shell observer receives Chrome's background event asynchronously.
            render("",true);
            top.removeCallbacks(refreshStatus);
            top.postDelayed(refreshStatus,450);
        }
        refreshOnStart=true;
    }
    @Override protected void onStop() {
        Control.detach(this);
        checkReturn=false;
        top.removeCallbacks(refreshStatus);
        top.removeCallbacks(verifyPause);
        super.onStop();
    }

    private LinearLayout column() {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    private LinearLayout.LayoutParams grow(){return new LinearLayout.LayoutParams(-1,0,1);}
    private LinearLayout row(LinearLayout group){
        LinearLayout r=new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        group.addView(r,wrap());
        return r;
    }
    private LinearLayout block(LinearLayout parent,boolean fill){
        LinearLayout b=column();
        b.setBackground(panel(paper));
        b.setPadding(px(16),px(10),px(16),px(10));
        parent.addView(b,fill?grow():wrap());
        return b;
    }
    private void divider(LinearLayout r){
        r.addView(new Space(this),new LinearLayout.LayoutParams(px(8),1));
    }
    private android.graphics.drawable.RippleDrawable ripple(int color){
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x408ba6a5),panel(color),null);
    }
    private TextView fit(LinearLayout group,String text,int size,int color,boolean bold,int lines){
        TextView t=label(group,text,size,color,bold);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMaxLines(lines);
        auto(t,size);
        return t;
    }
    private void auto(TextView t,int size){
        float scaled=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                size,getResources().getDisplayMetrics());
        t.setAutoSizeTextTypeUniformWithConfiguration(px(12),Math.max(px(12)+1,Math.round(scaled)),
                Math.max(1,px(1)),android.util.TypedValue.COMPLEX_UNIT_PX);
    }
    private Button icon(LinearLayout r,int mark,String name,View.OnClickListener listener){
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setTextSize(1);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(0,px(12),0,0);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(name);
        b.setTooltipText(name);
        b.setBackground(ripple(0));
        b.setCompoundDrawablesWithIntrinsicBounds(null,new Mark(mark,accent,px(23)),null,null);
        b.setOnClickListener(listener);
        r.addView(b,new LinearLayout.LayoutParams(px(48),px(48)));
        return b;
    }
    private void option(LinearLayout parent,int mark,String title,View.OnClickListener listener){
        Button b=action(row(parent),mark,title,false,listener);
        b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        b.setBackground(ripple(paper));
        b.setCompoundDrawablesWithIntrinsicBounds(new Mark(mark,accent,px(21)),null,
                new Mark(Mark.NEXT,faint,px(19)),null);
        b.setCompoundDrawablePadding(px(12));
        actions.remove(b);
    }
    private Button action(LinearLayout r,int mark,String name,boolean primary,View.OnClickListener listener){
        Button b=icon(r,mark,name,listener);
        b.setText(name);
        b.setMaxLines(2);
        b.setTextColor(primary?paper:accent);
        b.setBackground(ripple(primary?accent:tint));
        b.setCompoundDrawablesWithIntrinsicBounds(new Mark(mark,primary?paper:accent,px(18)),null,null,null);
        b.setCompoundDrawablePadding(px(5));
        b.setPadding(px(8),0,px(8),0);
        b.setLayoutParams(new LinearLayout.LayoutParams(0,px(52),1));
        auto(b,16);
        actions.add(b);
        return b;
    }

    /** Keep all actions on screen even when the report does not fit on one page. */
    private final class Pages extends LinearLayout {
        String body="";
        private final TextView text,count;
        private final Button prev,next;
        private final List<Integer> starts=new ArrayList<>();
        private int page;
        Pages(){
            super(MainActivity.this);
            setOrientation(VERTICAL);
            text=label(block(this,true),"",16,ink,false);
            text.setLayoutParams(grow());
            text.setTextIsSelectable(true);
            text.setIncludeFontPadding(false);
            text.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            text.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            LinearLayout bar=row(this);
            prev=icon(bar,Mark.BACK,tr("Previous page","Предыдущая страница"),v->{page--;showPage();});
            count=fit(bar,"",14,faint,true,1);
            count.setGravity(Gravity.CENTER);
            count.setLayoutParams(new LayoutParams(0,px(48),1));
            next=icon(bar,Mark.NEXT,tr("Next page","Следующая страница"),v->{page++;showPage();});
            text.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                if(r-l!=or-ol || b-t!=ob-ot) paginate();
            });
        }
        void set(String report){
            page=0;
            update(report);
        }
        void update(String report){
            body=report;
            // showPage clamps to the last available page if the new report is shorter.
            paginate();
        }
        private void paginate(){
            int w=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight();
            int h=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom();
            if(w<1||h<1) return;
            android.text.Layout layout=android.text.StaticLayout.Builder.obtain(body,0,body.length(),text.getPaint(),w)
                    .setIncludePad(false).setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE).build();
            starts.clear();
            starts.add(0);
            int origin=0;
            for(int i=1;i<layout.getLineCount();i++){
                if(layout.getLineBottom(i)-origin>h){
                    starts.add(layout.getLineStart(i));
                    origin=layout.getLineTop(i);
                }
            }
            showPage();
        }
        private void showPage(){
            if(starts.isEmpty())return;
            page=Math.max(0,Math.min(page,starts.size()-1));
            text.setText(body.substring(starts.get(page),page+1<starts.size()?starts.get(page+1):body.length()));
            count.setText((page+1)+" / "+starts.size());
            prev.setEnabled(page>0);
            next.setEnabled(page+1<starts.size());
            prev.setAlpha(prev.isEnabled()?1:0.35f);
            next.setAlpha(next.isEnabled()?1:0.35f);
        }
    }

    private GradientDrawable panel(int color) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(16));
        return bg;
    }

    private TextView label(LinearLayout group,String text,int size,int color,boolean heading) {
        TextView view=new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0,px(5),0,px(5));
        if (heading) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
            view.setAccessibilityHeading(true);
        }
        group.addView(view,wrap());
        return view;
    }

    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(),0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return ""; }
    }

    private void open(String suffix) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/krotname/SplitTimeZone"+suffix)));
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this,tr("No browser available","Браузер недоступен"),Toast.LENGTH_LONG).show();
        }
    }

    private void appearance() {
        String[] values={tr("System","Как в системе"),tr("Light","Светлое"),tr("Dark","Тёмное")};
        new AlertDialog.Builder(this).setTitle(tr("Appearance","Оформление"))
                .setSingleChoiceItems(values,getPreferences(0).getInt("theme",0),(dialog,index)->{
                    dialog.dismiss();
                    getPreferences(0).edit().putInt("theme",index).apply();
                    recreate();
                }).show();
    }

    private void language() {
        LocaleManager manager = getSystemService(LocaleManager.class);
        LocaleList locales = manager.getApplicationLocales();
        String[] values={tr("System","Как в системе"),"English","Русский"};
        new AlertDialog.Builder(this).setTitle(tr("Language","Язык"))
                .setSingleChoiceItems(values,locales.isEmpty()?0:ru?2:1,(dialog,index)->{
                    dialog.dismiss();
                    manager.setApplicationLocales(LocaleList.forLanguageTags(index==0?"":index==1?"en":"ru"));
                }).show();
    }

    private void configure() {
        final String names;
        try { names = String.join("\n",Domains.parse(domains.getText().toString())); }
        catch (IllegalArgumentException ex) {
            domains.setError(tr("Enter hostnames only, one per line","Введите домены без ссылок, по одному на строку"));
            return;
        }
        new AlertDialog.Builder(this).setTitle(tr("Set home network?","Сохранить домашнюю сеть?"))
            .setMessage(!rootMode()?tr("Allow local debugging of Chrome tabs on this Wi-Fi? Android keeps its own time zone. Exit checks use cleanip.io, ipinfo.io and ipwho.is.",
                    "Разрешить локальную отладку вкладок Chrome в этой сети? Часовой пояс Android сохранится. Проверки IP через cleanip.io, ipinfo.io и ipwho.is.") : tr("Save the current gateway, enable startup with root and allow local Chrome debugging for time zones?",
                    "Сохранить текущий шлюз, включить автозапуск через root и разрешить локальную отладку Chrome для смены пояса?"))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,i)->{display(HOME);command("apply",names);}).show();
    }

    private boolean rootMode() { return getPreferences(0).getBoolean("magisk",false); }

    private EditText number(LinearLayout group,String hint,boolean password) {
        EditText field=new EditText(this);
        field.setHint(hint);
        field.setTextColor(ink);
        field.setHintTextColor(faint);
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER |
                (password?android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD:0));
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(password?6:5)});
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        group.addView(field,wrap());
        return field;
    }

    private void pairing(){
        if(WirelessService.started){render("stop-first",false);return;}
        LinearLayout pane=column();
        pane.setPadding(px(20),px(12),px(20),px(8));
        pane.setBackgroundColor(surface);
        label(pane,tr("Open Wireless debugging → Pair with code. Use trusted Wi-Fi only.",
            "Беспроводная отладка → Сопряжение по коду. Только в доверенной сети."),15,ink,false);
        EditText pairPort=number(pane,tr("Pairing port","Порт сопряжения"),false);
        EditText code=number(pane,tr("Six-digit code","Код из шести цифр"),true);
        pairPort.setSingleLine();
        code.setSingleLine();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("Pair this phone","Сопряжение на этом телефоне"))
            .setView(pane).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(tr("Pair","Подключить"),null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->code.getText().clear());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            final int p;
            try{p=WirelessRules.port(pairPort.getText().toString());}
            catch(IllegalArgumentException ex){pairPort.setError("1024–65535");return;}
            String value=code.getText().toString();
            if(!WirelessRules.code(value)){code.setError(tr("Enter six digits","Введите шесть цифр"));return;}
            dialog.dismiss();
            display(HOME);
            Control.submit(getApplicationContext(),"pair",p+" "+value);
        });
    }

    private void command(String action,String names) {
        top.removeCallbacks(verifyPause);
        if(rootMode()) {
            if(WirelessService.started){render("stop-first",false);return;}
            Control.submit(getApplicationContext(),action,names);
            return;
        }
        Intent service=new Intent(this,WirelessService.class);
        if(action.equals("status")){render(WirelessService.state,false);return;}
        if(action.equals("disable")){
            stopService(service);
            render("disabled",false);
            return;
        }
        if(!getPreferences(0).getBoolean("paired",false)){pairing();return;}
        if(action.equals("apply"))service.putExtra("domains",names);
        else if(!getPreferences(0).contains("home")){render("empty",false);return;}
        String value=connectionPort.getText().toString().trim();
        if(!value.isEmpty()){
            try{service.putExtra("port",WirelessRules.port(value));}
            catch(IllegalArgumentException e){display(SERVICE);connectionPort.setError("1024–65535");return;}
        }
        try{
            startForegroundService(service);
            render("starting",false);
            if(checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0
                    && !getPreferences(0).getBoolean("asked",false)){
                getPreferences(0).edit().putBoolean("asked",true).apply();
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
            }
        }catch(RuntimeException e){render("observe",false);}
    }

    @Override public void render(String value,boolean busy) {
        deviceZone.setText(TimeZone.getDefault().getID());
        exitZone.setText(tr("Unknown","Неизвестен"));
        lastClock.setVisibility(View.GONE);
        noClock.setVisibility(View.VISIBLE);
        showStatus(value,busy);
        if(!busy) {
            checkReturn=false;
            details.update(status.getText()+"\n\n"+detail.getText());
        }
    }
    private void showStatus(String value,boolean busy) {
        for (Button b : actions) {
            b.setEnabled(!busy);
            b.setAlpha(busy?0.55f:1f);
        }
        domains.setEnabled(!busy);
        mode.setEnabled(!busy);
        detail.setText(tr("Android time zone","Часовой пояс Android")+" · "+TimeZone.getDefault().getID());
        if (busy) { status.setText(tr("Checking…","Проверяю…")); return; }
        int separator=value.indexOf(' ');
        if(value.startsWith("pair-error ") || value.startsWith("port ") || value.startsWith("observe ")){
            detail.append("\n"+value.substring(separator+1));
            value=value.substring(0,separator);
        }
        switch (value) {
            case "root-unavailable":
                status.setText(tr("Root status unavailable","Статус root недоступен"));
                detail.append(tr("\nCheck access for SplitTimeZone in Magisk or KernelSU. Worker status is unknown.",
                    "\nПроверьте доступ SplitTimeZone в Magisk или KernelSU. Состояние службы неизвестно."));
                return;
            case "stop-first": status.setText(tr("Stop the active mode first.","Сначала остановите активный режим.")); return;
            case "paired": status.setText(tr("Paired. Now save this Wi-Fi.","Сопряжение выполнено. Теперь сохраните сеть.")); return;
            case "pair-error": status.setText(tr("Pairing failed. Check the pairing port and get a new code.","Сопряжение не удалось. Проверьте порт сопряжения и получите новый код.")); return;
            case "connecting": status.setText(tr("Connecting to this phone…","Подключение к телефону…")); return;
            case "vpn": status.setText(tr("Paused · VPN on this phone","Пауза · VPN на телефоне")); return;
            case "away": status.setText(tr("Paused outside home Wi-Fi","Пауза вне домашней сети")); return;
            case "port": status.setText(tr("Check wireless debugging and its connection port, then resume.","Проверьте беспроводную отладку и порт подключения, затем включите снова.")); return;
            case "observe": status.setText(tr("Cannot monitor Chrome. Check Chrome and resume.","Не удалось отслеживать Chrome. Проверьте браузер и включите снова.")); return;
            case "": status.setText(tr("Check the local service","Проверьте состояние службы")); return;
            case "disabled": rootRunning=false;status.setText(tr("Disabled","Отключено")); return;
            case "stopped": rootRunning=false;status.setText(tr("Stopped. Resume saved settings.","Служба остановлена. Включите её с сохранёнными настройками.")); return;
            case "starting": status.setText(tr("Starting…","Запуск…")); return;
            case "managed": status.setText(tr("Managed rules. Resume saved settings.","Правила заданы отдельно. Включите с сохранёнными настройками.")); return;
            case "empty": status.setText(tr("Set your home Wi-Fi first.","Сначала сохраните домашнюю сеть.")); return;
            case "wifi": status.setText(tr("Connect to home Wi-Fi and try again.","Подключитесь к домашней сети и повторите.")); return;
            case "timeout": status.setText(tr("Timed out. Check status before retrying.","Время ожидания истекло. Перед повтором проверьте статус.")); return;
        }
        try {
            JSONObject s = new JSONObject(value);
            String zone = s.optString("zone");
            String message;
            // The first local snapshot can precede Chrome's pause on some devices.
            // Recheck it once while the dashboard is visible. No background timer.
            String phase=s.getString("status");
            if(checkReturn && current==HOME && ("running".equals(phase) || "waiting-zone".equals(phase)))
                top.postDelayed(verifyPause,3000);
            switch(phase) {
                case "vpn": message=tr("Paused · VPN on this phone","Пауза · VPN на телефоне"); break;
                case "idle-away": message=tr("Paused outside home Wi-Fi","Пауза вне домашней сети"); break;
                case "idle-chrome": message=tr("At home · waiting for Chrome","Дома · ожидание Chrome"); break;
                case "running": message=tr("Running · tabs adjusted ","Работает · вкладок с заменой ")+s.getInt("active"); break;
                case "waiting-zone": message=tr("Verifying exit time zone","Проверка пояса выхода"); break;
                default: message=tr("Waiting for Chrome","Ожидание Chrome");
            }
            rootRunning=rootMode();
            status.setText(message);
            if(!zone.isEmpty() && Arrays.asList(TimeZone.getAvailableIDs()).contains(zone)) {
                exitZone.setText(zone);
                lastClock.setTimeZone(zone);
                lastClock.setVisibility(View.VISIBLE);
                noClock.setVisibility(View.GONE);
            }
            long now=android.os.SystemClock.elapsedRealtime();
            long scan=s.optLong("lastScan"), checked=s.optLong("checked");
            if(scan>0 && scan<=now) {
                String summary;
                switch(s.optString("lastState")) {
                    case "assigned": summary=tr("Assigned to tabs","Назначено вкладкам")+" · "+s.optInt("lastApplied"); break;
                    case "retry":
                        summary=tr("Retry pending","Ожидают повтора")+" · "+s.optInt("lastWaiting");
                        String failure=s.optString("lastFailure");
                        if(failure.matches("[a-z]+-[A-Za-z0-9-]{1,48}"))summary+=" · "+failure;
                        break;
                    case "unmatched": summary=tr("No matching tabs","Нет подходящих вкладок"); break;
                    case "waiting-chrome": summary=tr("Chrome unavailable","Нет связи с Chrome"); break;
                    case "scanning": summary=tr("Checking tabs","Проверка вкладок"); break;
                    default: summary=tr("Exit unconfirmed","Выход не подтверждён");
                }
                detail.append(tr("\nLast scan · ","\nПоследняя проверка · ")+((now-scan)/1000)+tr(" s ago"," с назад")+"\n"+summary);
                detail.append(tr("\nPage time not independently verified","\nВремя на странице отдельно не проверено"));
            }
            if(checked>0 && checked<=now)
                detail.append(tr("\nExit check · ","\nПроверка выхода · ")+((now-checked)/1000)+tr(" s ago"," с назад"));
            if (!zone.isEmpty()) detail.append(tr("\nLast exit · ","\nПоследний выход · ")+zone);
            detail.append(tr("\nTab scans · ","\nПроверки вкладок · ")+s.getInt("cycles")
                    +tr("\nExit checks · ","\nПроверки выхода · ")+s.getInt("requests"));
            if (s.optInt("retry")>0) detail.append(tr("\nPending tabs · ","\nВкладки в ожидании · ")+s.optInt("retry"));
        } catch (Exception e) {
            status.setText(tr("No confirmation. Check root access and Chrome, then check status.",
                    "Нет подтверждения. Проверьте права root, Chrome и статус службы."));
        }
    }
}
