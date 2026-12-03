package ru.andre.tgproxy;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;

public final class MainActivity extends Activity {
    static final String DEFAULT_HOST="";
    private EditText host,token;
    private Switch workerMode;
    private TextView status;
    private TextView domainStatus,appStatus;private Button installUpdate;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable() { public void run() { status.setText(ProxyService.status);domainStatus.setText(DomainUpdates.status);appStatus.setText(AppUpdates.status);installUpdate.setEnabled(AppUpdates.available!=null&&!AppUpdates.busy); timer.postDelayed(this,1000); } };
    private int dp(int value) { return (int)(getResources().getDisplayMetrics().density*value+0.5f); }
    private TextView text(String value,int size) { TextView v=new TextView(this); v.setText(value); v.setTextSize(size); v.setTextColor(Color.rgb(25,41,66)); v.setPadding(0,dp(8),0,dp(8)); return v; }
    private Button button(LinearLayout layout,String title,View.OnClickListener action) { Button b=new Button(this); b.setText(title); b.setAllCaps(false); b.setOnClickListener(action); layout.addView(b,new LinearLayout.LayoutParams(-1,dp(56)));return b; }
    public void onCreate(Bundle state) {
        super.onCreate(state);
        DomainUpdates.load(new java.io.File(getFilesDir(),"cf-domains-v1.txt"));
        getWindow().setStatusBarColor(Color.rgb(241,246,254)); getWindow().setNavigationBarColor(Color.rgb(241,246,254));
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        ScrollView scroll=new ScrollView(this); LinearLayout layout=new LinearLayout(this); layout.setOrientation(1); layout.setPadding(dp(24),dp(28),dp(24),dp(24)); layout.setBackgroundColor(Color.rgb(241,246,254)); scroll.addView(layout);
        layout.setOnApplyWindowInsetsListener((view,insets) -> { view.setPadding(dp(24),dp(28)+insets.getSystemWindowInsetTop(),dp(24),dp(24)+insets.getSystemWindowInsetBottom()); return insets; });
        layout.addView(text("RelayFox",28));
        layout.addView(text("Автоматическое подключение, как в TgWsProxy на компьютере",16));
        status=text(ProxyService.status,17); layout.addView(status);
        workerMode=new Switch(this);workerMode.setText("Использовать свой Worker");workerMode.setChecked(getSharedPreferences("proxy",0).getBoolean("workerMode",false));layout.addView(workerMode);
        TextView hostLabel=text("Адрес Worker",14);layout.addView(hostLabel);
        host=new EditText(this); host.setSingleLine(true); host.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI); host.setText(getSharedPreferences("proxy",0).getString("host",DEFAULT_HOST)); host.setHint("имя.workers.dev");host.setTextSize(15); layout.addView(host);
        TextView tokenLabel=text("Ключ ACCESS_TOKEN",14);layout.addView(tokenLabel);
        token=new EditText(this); token.setSingleLine(true); token.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD); token.setHint(getSharedPreferences("proxy",0).contains("token")?"Ключ сохранён. Оставь поле пустым":"Вставь ключ из Cloudflare (от 32 символов)"); token.setSaveEnabled(false); token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); layout.addView(token);
        workerMode.setOnCheckedChangeListener((button,checked)->{for(View v:new View[]{hostLabel,host,tokenLabel,token})v.setVisibility(checked?View.VISIBLE:View.GONE);});
        for(View v:new View[]{hostLabel,host,tokenLabel,token})v.setVisibility(workerMode.isChecked()?View.VISIBLE:View.GONE);
        button(layout,"Запустить прокси",view -> startProxy());
        button(layout,"Подключить в Telegram",view -> {
            if(!ProxyService.running) { toast("Сначала запусти прокси"); return; }
            try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("tg://socks?server=127.0.0.1&port=10808"))); }
            catch(ActivityNotFoundException e) { toast("Открой Telegram и добавь SOCKS5: 127.0.0.1, порт 10808"); }
        });
        button(layout,"Выключить",view -> stopService(new Intent(this,ProxyService.class)));
        domainStatus=text(DomainUpdates.status,14);layout.addView(domainStatus);
        button(layout,"Обновить адреса сейчас",view->new Thread(()->DomainUpdates.refresh(new java.io.File(getFilesDir(),"cf-domains-v1.txt")),"domain-update").start());
        appStatus=text(AppUpdates.status,14);layout.addView(appStatus);
        button(layout,"Проверить обновления приложения",view->AppUpdates.check(this,true));
        installUpdate=button(layout,"Установить обновление",view->AppUpdates.download(this));installUpdate.setEnabled(false);
        layout.addView(text("В автоматическом режиме ключ и адрес сервера вводить не нужно. После запуска нажми «Подключить в Telegram».\n\nРучная настройка: SOCKS5 · 127.0.0.1 · порт 10808 · без логина и пароля.\n\nПоддерживаются IPv4-подключения Telegram. Звонки через прокси не поддерживаются.",14));
        layout.addView(text("Версия "+version()+" · личная сборка",12));
        setContentView(scroll);
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},1);
    }
    private void startProxy() {
        if(!workerMode.isChecked()) {
            if(!getSharedPreferences("proxy",0).edit().putBoolean("workerMode",false).commit()){error("Не удалось сохранить режим");return;}
            if(ProxyService.running){toast("Прокси уже запущен. Для смены режима выключи его и запусти снова.");return;}
            try{startForegroundService(new Intent(this,ProxyService.class));}catch(Exception e){error("Не удалось запустить службу");}
            return;
        }
        String worker=host.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        worker=worker.replaceFirst("^https://","").replaceFirst("/$","");
        if(!worker.matches("[a-z0-9][a-z0-9.-]{0,250}\\.workers\\.dev")) { error("Введи адрес вида имя.workers.dev"); return; }
        try {
            String value=token.getText().toString();
            if(value.isEmpty()) value=SecretStore.load(this);
            if(value.length()<32) { error("Ключ слишком короткий: "+value.length()+" символов. Нужно минимум 32."); return; }
            if(!value.matches("[\\x21-\\x7e]+")) { error("Ключ содержит пробелы или символы вне английской раскладки. Используй тот же ключ, что в Cloudflare."); return; }
            SecretStore.save(this,value);
            if(!getSharedPreferences("proxy",0).edit().putString("host",worker).putBoolean("workerMode",true).commit()) throw new Exception();
            token.setText(""); token.setHint("Ключ сохранён. Оставь поле пустым");
            if(ProxyService.running) { toast("Настройки сохранены. Выключи и снова запусти прокси для применения."); return; }
            startForegroundService(new Intent(this,ProxyService.class));
        } catch(Exception e) { error("Не удалось сохранить ключ или запустить службу"); }
    }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_LONG).show(); }
    private String version(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "—";}}
    private void error(String message) { ProxyService.status=message; status.setText(message); toast(message); }
    public void onResume() { super.onResume(); timer.post(refresh);AppUpdates.check(this,false); }
    public void onPause() { timer.removeCallbacks(refresh); super.onPause(); }
}

