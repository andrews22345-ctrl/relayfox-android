package ru.andre.tgproxy;
import android.app.*;
import android.content.*;
import android.os.*;

public final class ProxyService extends Service {
    static volatile String status="Прокси выключен";
    static volatile boolean running;
    private ProxyCore proxy;
    private java.util.concurrent.ScheduledExecutorService updates;
    public android.os.IBinder onBind(Intent intent) { return null; }
    private Notification notification(String text) {
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,ProxyService.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"proxy").setSmallIcon(R.drawable.icon).setContentTitle("Tg-proxy").setContentText(text).setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"Выключить",stop).build()).build();
    }
    public int onStartCommand(Intent intent,int flags,int startId) {
        if(intent!=null && "STOP".equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("proxy","Работа прокси",NotificationManager.IMPORTANCE_LOW));
        startForeground(1,notification("Запуск…"));
        if(proxy!=null) return START_NOT_STICKY;
        try {
            boolean workerMode=getSharedPreferences("proxy",0).getBoolean("workerMode",false);
            DomainUpdates.load(new java.io.File(getFilesDir(),"cf-domains-v1.txt"));
            String host=workerMode?getSharedPreferences("proxy",0).getString("host",MainActivity.DEFAULT_HOST):null;
            String token=workerMode?SecretStore.load(this):null;
            proxy=new ProxyCore(host,token,10808,text -> { status=text; manager.notify(1,notification(text)); });
            running=true; proxy.start();
            updates=java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
            if(!workerMode)updates.scheduleWithFixedDelay(()->DomainUpdates.refresh(new java.io.File(getFilesDir(),"cf-domains-v1.txt")),0,1,java.util.concurrent.TimeUnit.HOURS);
            updates.scheduleWithFixedDelay(()->AppUpdates.check(this,false),0,24,java.util.concurrent.TimeUnit.HOURS);
        } catch(Exception e) { status="Не удалось запустить прокси. Проверь настройки и свободный порт 10808."; stopSelf(); }
        return START_NOT_STICKY;
    }
    public void onDestroy() {
        running=false;
        if(updates!=null)updates.shutdownNow();
        if(proxy!=null) { proxy.close(); proxy=null; }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}


