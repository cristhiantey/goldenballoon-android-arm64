package org.goldenballoon.mobile;

import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.net.wifi.WpsInfo;
import android.net.wifi.p2p.*;
import android.os.*;
import android.widget.ArrayAdapter;
import java.io.*;
import java.net.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/** Process resident local session. Both endpoints run their own renderer. */
final class NativeRoom implements AutoCloseable {
    interface Listener {
        void status(String message);
        void peer(int localSlot);
    }
    static native String fingerprint(String romPath);
    static native boolean prepare(String fingerprint, int localSlot, int epoch,
                                  long seed, int firstCharacter, int secondCharacter,
                                  int firstVehicle, int secondVehicle, int track);
    static native int[] nextInput();
    static native boolean acceptInput(int tick, int buttons, int x, int y);
    static native void stopNative();
    static native void setMenuConnected(boolean connected);
    static native void setMenuSlot(int slot);
    static native void requestTitleReset();
    static native void requestPeerMenuEntry();
    static native boolean pollMenuEntry();
    static native void allowMenuEntry(int seat);
    static native int[] nextMenuInput();
    static native boolean acceptMenuInput(int tick,int buttons,int x,int y);
    static native int[] pollRetailRace();
    static native void beginNativeRace();
    static final int PORT=37233, MAGIC=0x47424e32, VERSION=4;
    static final UUID SERVICE=UUID.fromString("ff31493b-f808-44ec-9a1e-b969152a1f6f");
    static final int START=2, ACK=3, INPUT=4, BYE=5, BEGIN=6, GO=7, MENU=8, RACE=9;
    static NativeRoom current;
    static void load(GameActivity activity) {
        // GameActivity has already selected and loaded the ROM-specific engine.
        // Loading the hard-coded v80 library here would put both game engines in
        // one process and could bind JNI to the wrong ROM profile.
        System.loadLibrary("c++_shared");
        System.loadLibrary("SDL2");
        System.loadLibrary(activity.selectedNativeEngineLibrary());
    }

    private final GameActivity room;
    private final Listener listener;
    private final ExecutorService io=Executors.newCachedThreadPool();
    private final Handler wifiHandler=new Handler(Looper.getMainLooper());
    private Runnable wifiRescan;
    private final String romFingerprint;
    private volatile boolean open=true, playing, prepared, acknowledged;
    private volatile boolean ownEntered, peerEntered, menuOpened, sentRace, raceSentOnWire;
    private volatile boolean menuPumpStarted;
    private volatile int[] localRace, remoteRace;
    private volatile int localSlot=-1;
    private final java.util.concurrent.atomic.AtomicBoolean starting=new java.util.concurrent.atomic.AtomicBoolean();
    private volatile Closeable connection;
    private volatile String lanInviteCode="";
    private volatile DataOutputStream output;
    private volatile ServerSocket server;
    private volatile BluetoothServerSocket btServer;
    private WifiP2pManager wifi;
    private WifiP2pManager.Channel channel;
    private BroadcastReceiver receiver;
    private final ArrayList<WifiP2pDevice> peers=new ArrayList<>();
    private boolean chooserShown, connecting;
    private volatile boolean ownsWifiGroup;
    private final Object writeLock=new Object();
    int seat(){return localSlot;}
    String lanInviteCode(){return lanInviteCode;}

    /** Host a real TCP room on the current LAN/hotspot without the signaling service. */
    String hostLan() throws IOException {
        if(!open)throw new IOException("La sala ya está cerrada.");
        Inet4Address address=findLanIpv4();
        if(address==null)throw new IOException("No hay una IPv4 LAN disponible. Conecta ambos teléfonos a la misma Wi-Fi o activa un hotspot.");
        ServerSocket listener=new ServerSocket();
        try{listener.setReuseAddress(true);listener.bind(new InetSocketAddress("0.0.0.0",PORT),1);server=listener;}
        catch(IOException ex){quietly(listener);throw new IOException("No se pudo abrir el puerto TCP "+PORT+". Cierra otra sala o revisa el firewall/hotspot.",ex);}
        lanInviteCode="GBLAN://"+address.getHostAddress()+":"+PORT;
        status("Sala LAN real creada · comparte este código con el otro teléfono: "+lanInviteCode+". Ambos deben estar en la misma Wi-Fi/hotspot.");
        io.execute(()->{try{Socket accepted=listener.accept();if(!open){quietly(accepted);return;}bindSocket(accepted,0);}catch(IOException ex){lost(ex);}});
        return lanInviteCode;
    }

    /** Join an explicit LAN invite; the address is validated and the connection is direct. */
    void joinLan(String invite) throws IOException {
        Matcher matcher=Pattern.compile("(?i)GBLAN://((?:[0-9]{1,3}\\.){3}[0-9]{1,3}):([0-9]{1,5})").matcher(invite==null?"":invite.trim());
        if(!matcher.find())throw new IOException("Código LAN no válido. Pega el código completo GBLAN://IP:37233.");
        String[] octets=matcher.group(1).split("\\.");
        for(String part:octets){int n;try{n=Integer.parseInt(part);}catch(NumberFormatException ex){throw new IOException("La IP del código LAN no es válida.",ex);}if(n<0||n>255)throw new IOException("La IP del código LAN no es válida.");}
        int port;try{port=Integer.parseInt(matcher.group(2));}catch(NumberFormatException ex){throw new IOException("El puerto del código LAN no es válido.",ex);}
        if(port<1||port>65535)throw new IOException("El puerto del código LAN debe estar entre 1 y 65535.");
        final InetSocketAddress target=new InetSocketAddress(matcher.group(1),port);
        status("Conectando directamente por LAN a "+target.getAddress().getHostAddress()+":"+port+"…");
        io.execute(()->{Socket socket=new Socket();try{socket.connect(target,8000);if(!open){quietly(socket);return;}bindSocket(socket,1);}catch(IOException ex){quietly(socket);lost(new IOException("No se pudo unir a la sala LAN. Comprueba que ambos teléfonos estén en la misma Wi-Fi/hotspot, que el código siga activo y que el puerto TCP "+port+" no esté bloqueado. "+ex.getMessage(),ex));}});
    }

    private static Inet4Address findLanIpv4(){
        Inet4Address fallback=null;
        try{Enumeration<NetworkInterface> interfaces=NetworkInterface.getNetworkInterfaces();while(interfaces!=null&&interfaces.hasMoreElements()){NetworkInterface network=interfaces.nextElement();try{if(!network.isUp()||network.isLoopback()||network.isVirtual())continue;}catch(SocketException ex){continue;}Enumeration<InetAddress> addresses=network.getInetAddresses();while(addresses.hasMoreElements()){InetAddress a=addresses.nextElement();if(!(a instanceof Inet4Address)||a.isLoopbackAddress()||a.isLinkLocalAddress())continue;byte[] b=a.getAddress();if((b[0]&255)==169&&(b[1]&255)==254)continue;Inet4Address ipv4=(Inet4Address)a;if(ipv4.isSiteLocalAddress())return ipv4;if(fallback==null)fallback=ipv4;}}}catch(Exception ignored){}return fallback;
    }

    NativeRoom(GameActivity room, Listener listener) throws IOException {
        this.room=room;this.listener=listener;
        load(room);
        File selectedRom=LegacyModManager.activeRom(room);
        if(selectedRom==null)selectedRom=new File(room.getFilesDir(),"game.rom");
        romFingerprint=fingerprint(selectedRom.getAbsolutePath());
        if(romFingerprint==null)throw new IOException("Importa una ROM compatible antes de crear o entrar en una sala.");
        current=this;
    }
    private void status(String message){room.runOnUiThread(()->listener.status(message));}
    private void refresh(){room.runOnUiThread(()->listener.peer(localSlot));}
    private void restartFrontend(){
        Handler handler=new Handler(Looper.getMainLooper());
        for(int seconds=3;seconds>=0;seconds--){
            final int remaining=seconds;
            handler.postDelayed(()->{
                if(!open || localSlot<0)return;
                if(remaining>0)status("J"+(localSlot+1)+" conectado · reiniciando menú en "+remaining+"…");
                else {requestTitleReset();status("Menú listo · J1 selecciona MULTIJUGADOR; J2 entrará automáticamente.");}
            },(3-seconds)*1000L);
        }
    }
    synchronized void pollNativeMenu(){
        if(!open || localSlot<0 || playing)return;
        if(!ownEntered && pollMenuEntry()){
            ownEntered=true;
            io.execute(()->{try{
                synchronized(writeLock){output.writeByte(BEGIN);output.flush();}
                maybeOpenMenu();
            }catch(IOException ex){lost(ex);}});
        }
        if(menuOpened && !sentRace){
            int[] result=pollRetailRace();
            if(result!=null){
                localRace=result;sentRace=true;
                io.execute(()->{try{
                    synchronized(writeLock){output.writeByte(RACE);writeInts(output,result);output.flush();}
                    raceSentOnWire=true;
                    maybeLaunch();
                }catch(IOException ex){lost(ex);}});
            }
        }
    }
    /** Keep the native menu/race handshake moving independently from Android UI telemetry.
     *  The old path only polled from GameActivity every 250 ms while foregrounded;
     *  if that callback was delayed, the engine could already be under a black
     *  FADE_STAY waiting for BEGIN/RACE. This pump owns no rendering and is safe
     *  to run on the room executor. pollNativeMenu() is synchronized so the
     *  optional UI telemetry call cannot duplicate BEGIN/RACE packets. */
    private synchronized void startMenuPump(){
        if(menuPumpStarted)return;
        menuPumpStarted=true;
        io.execute(()->{
            try {
                while(open && !playing){
                    pollNativeMenu();
                    Thread.sleep(8);
                }
            } catch(InterruptedException ignored){
                Thread.currentThread().interrupt();
            }
        });
    }

    private static void writeInts(DataOutputStream out,int[] values) throws IOException {
        for(int value:values)out.writeInt(value);
    }
    private static int[] readInts(DataInputStream in,int count) throws IOException {
        int[] values=new int[count];for(int i=0;i<count;i++)values[i]=in.readInt();return values;
    }
    private synchronized void maybeOpenMenu() throws IOException {
        if(!open || localSlot!=0 || !ownEntered || !peerEntered || menuOpened)return;
        synchronized(writeLock){output.writeByte(GO);output.flush();}
        menuOpened=true;allowMenuEntry(0);
        status("J1 y J2 · selección original sincronizada.");
    }
    private void maybeLaunch(){
        if(!open || localSlot!=0 || !raceSentOnWire || localRace==null || remoteRace==null ||
           !starting.compareAndSet(false,true))return;
        if(!Arrays.equals(localRace,remoteRace)){
            lost(new IOException("Los menús no coincidieron. Reinicia la sala."));return;
        }
        io.execute(()->{
            try {
                int epoch=1+new SecureRandom().nextInt(Integer.MAX_VALUE-1);
                long seed=new SecureRandom().nextLong();
                int[] selected=localRace;
                synchronized(writeLock){
                    output.writeByte(START);output.writeInt(epoch);output.writeLong(seed);
                    writeInts(output,selected);
                    output.flush();
                }
                if(!prepare(romFingerprint,0,epoch,seed,selected[0],selected[1],
                            selected[2],selected[3],selected[4]))
                    throw new IOException("El motor no aceptó la partida.");
                prepared=true;
                status("Preparando ambos motores…");
                if(acknowledged){beginNativeRace();play();}
            }catch(IOException ex){lost(ex);}
        });
    }
    private synchronized void play(){
        if(playing)return;
        playing=true;
        status("J"+(localSlot+1)+" conectado · iniciando carrera nativa…");
        status("J"+(localSlot+1)+" · cargando la pista seleccionada…");
        io.execute(()->{
            try {
                while(open && playing){
                    int[] sample=nextInput();
                    if(sample==null){Thread.sleep(1);continue;}
                    synchronized(writeLock){
                        int burst=0;
                        do {
                            output.writeByte(INPUT);output.writeInt(sample[0]);
                            output.writeShort(sample[1]);output.writeByte(sample[2]);
                            output.writeByte(sample[3]);
                            sample=++burst<8?nextInput():null;
                        }while(sample!=null);
                        output.flush();
                    }
                }
            }catch(Exception ex){lost(ex);}
        });
    }
    private void attach(Closeable socket,InputStream rawIn,OutputStream rawOut,int seat) throws IOException {
        if(!open)throw new IOException("La sala local ya se cerró.");
        connection=socket;
        DataInputStream in=new DataInputStream(new BufferedInputStream(rawIn));
        DataOutputStream out=new DataOutputStream(new BufferedOutputStream(rawOut));
        out.writeInt(MAGIC);out.writeInt(VERSION);out.writeUTF(romFingerprint);out.flush();
        if(in.readInt()!=MAGIC || in.readInt()!=VERSION)throw new IOException("Versión de juego incompatible.");
        if(!romFingerprint.equals(in.readUTF()))throw new IOException("Las ROM no son idénticas; importa la misma versión en ambos teléfonos.");
        output=out;localSlot=seat;
        setMenuConnected(true);
        setMenuSlot(seat);
        refresh();restartFrontend();
        startMenuPump();
        io.execute(()->{try{
            while(open && !playing){
                int[] sample=nextMenuInput();
                if(sample==null){Thread.sleep(1);continue;}
                synchronized(writeLock){
                    int burst=0;
                    do {
                        output.writeByte(MENU);writeInts(output,sample);
                        sample=++burst<8?nextMenuInput():null;
                    }while(sample!=null);
                    output.flush();
                }
            }
        }catch(Exception ex){lost(ex);}});
        while(open){
            int type=in.readUnsignedByte();
            switch(type){
                case BEGIN:
                    peerEntered=true;
                    if(seat==1 && !ownEntered)requestPeerMenuEntry();
                    maybeOpenMenu();break;
                case GO:
                    if(seat!=1 || !ownEntered)throw new IOException("Inicio de menú inesperado.");
                    menuOpened=true;allowMenuEntry(1);
                    status("J1 y J2 · selección original sincronizada.");break;
                case MENU:
                    int[] pad=readInts(in,4);
                    if(!acceptMenuInput(pad[0],pad[1],pad[2],pad[3]))
                        throw new IOException("Los menús perdieron la sincronía.");
                    break;
                case RACE:
                    remoteRace=readInts(in,5);maybeLaunch();break;
                case START:
                    if(seat!=1 || playing || localRace==null || remoteRace==null ||
                       !Arrays.equals(localRace,remoteRace))
                        throw new IOException("Inicio inesperado.");
                    int epoch=in.readInt();long seed=in.readLong();
                    int[] chosen=readInts(in,5);
                    if(!Arrays.equals(localRace,chosen) ||
                       !prepare(romFingerprint,1,epoch,seed,chosen[0],chosen[1],
                                chosen[2],chosen[3],chosen[4]))
                        throw new IOException("Partida incompatible.");
                    synchronized(writeLock){out.writeByte(ACK);out.flush();}
                    beginNativeRace();
                    play();break;
                case ACK:
                    if(seat!=0)throw new IOException("Confirmación inesperada.");
                    acknowledged=true;if(prepared){beginNativeRace();play();}break;
                case INPUT:
                    int tick=in.readInt(),buttons=in.readUnsignedShort();
                    int x=in.readByte(),y=in.readByte();
                    if(!acceptInput(tick,buttons,x,y))
                        throw new IOException("Entrada de carrera inválida o fuera de sincronía.");
                    break;
                case BYE:throw new EOFException("El otro jugador salió de la sala.");
                default:throw new IOException("Paquete local desconocido.");
            }
        }
    }
    private void lost(Exception ex){
        if(open){status("Conexión interrumpida: "+ex.getMessage());disconnect();}
    }
    private static void quietly(Closeable c){try{if(c!=null)c.close();}catch(IOException ignored){}}
    private void bindSocket(Socket socket,int slot) throws IOException {
        socket.setTcpNoDelay(true);socket.setKeepAlive(true);
        try{attach(socket,socket.getInputStream(),socket.getOutputStream(),slot);}
        finally{quietly(socket);if(open)lost(new EOFException("El otro teléfono se desconectó."));}
    }
    private void bindBluetooth(BluetoothSocket socket,int slot) throws IOException {
        try{attach(socket,socket.getInputStream(),socket.getOutputStream(),slot);}
        finally{quietly(socket);if(open)lost(new EOFException("El otro teléfono se desconectó."));}
    }
    private void ensureWifi() throws IOException {
        wifi=(WifiP2pManager)room.getSystemService(Context.WIFI_P2P_SERVICE);
        if(wifi==null)throw new IOException("Wi-Fi Direct no está disponible.");
        channel=wifi.initialize(room,room.getMainLooper(),()->failSetup("Canal Wi-Fi Direct interrumpido. Vuelve a intentar la conexión."));
    }
    void hostWifi() throws IOException {
        ensureWifi();
        status("Creando sala Wi-Fi Direct…");
        io.execute(()->{
            try(ServerSocket listener=new ServerSocket(PORT)){
                server=listener;
                if(!open)return;
                bindSocket(listener.accept(),0);
            }catch(IOException ex){lost(ex);}
        });
        try{wifi.createGroup(channel,new WifiP2pManager.ActionListener(){
            public void onSuccess(){if(open){ownsWifiGroup=true;status("Sala Wi-Fi Direct creada. Esperando al jugador 2…");}else try{wifi.removeGroup(channel,new WifiP2pManager.ActionListener(){public void onSuccess(){}public void onFailure(int ignored){}});}catch(RuntimeException ignored){}}
            public void onFailure(int reason){
                // V4.9: BUSY casi siempre significa que ya existe un grupo
                // Wi-Fi Direct persistente de una sesión anterior. Ese grupo
                // sirve igual: el servidor TCP ya está escuchando, así que se
                // continúa como anfitrión en vez de cerrar la sala.
                if(reason==WifiP2pManager.BUSY){
                    try{wifi.requestGroupInfo(channel,group->{
                        if(!open)return;
                        if(group!=null){status("Sala Wi-Fi Direct creada. Esperando al jugador 2…");}
                        else failSetup("No se pudo crear la sala Wi-Fi Direct ("+reason+"). Comprueba Wi-Fi y permisos.");
                    });return;}catch(SecurityException ignored){}
                }
                failSetup("No se pudo crear la sala Wi-Fi Direct ("+reason+"). Comprueba Wi-Fi y permisos.");
            }
        });}catch(SecurityException ex){throw new IOException("Concede el permiso Wi-Fi Direct.",ex);}
    }
    void joinWifi() throws IOException {
        ensureWifi();
        IntentFilter filter=new IntentFilter();
        filter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION);
        filter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
        receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){
            if(!open)return;
            try{
                if(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION.equals(i.getAction()))
                    wifi.requestPeers(channel,list->{
                        if(!open || chooserShown || connecting)return;
                        if(list.getDeviceList().isEmpty()){status("Buscando teléfonos cercanos… deja el otro teléfono en «Crear sala · Wi-Fi Direct».");return;}
                        peers.clear();peers.addAll(list.getDeviceList());chooserShown=true;
                        String[] labels=new String[peers.size()];
                        for(int n=0;n<labels.length;n++)labels[n]=peers.get(n).deviceName;
                        new AlertDialog.Builder(room).setTitle("Elegir sala cercana")
                            .setItems(labels,(d,index)->connectPeer(peers.get(index)))
                            .setNegativeButton("Cancelar",(d,w)->chooserShown=false).show();
                    });
                else if(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(i.getAction()))
                    wifi.requestConnectionInfo(channel,info->{
                        if(open && info.groupFormed && !info.isGroupOwner &&
                           info.groupOwnerAddress!=null && !connecting){
                            connecting=true;
                            io.execute(()->{try{
                                Socket socket=new Socket();socket.connect(new InetSocketAddress(info.groupOwnerAddress,PORT),8000);
                                if(!open){quietly(socket);return;}
                                bindSocket(socket,1);
                            }catch(IOException ex){connecting=false;lost(ex);}});
                        }
                    });
            }catch(SecurityException ex){failSetup("Permiso Wi-Fi Direct denegado. Actívalo y vuelve a intentar.");}
        }};
        if(Build.VERSION.SDK_INT>=33)room.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else room.registerReceiver(receiver,filter);
        discoverWifiPeers();
        scheduleWifiRescan();
    }
    private void discoverWifiPeers(){
        if(!open||wifi==null||channel==null||connecting||chooserShown)return;
        try{wifi.discoverPeers(channel,new WifiP2pManager.ActionListener(){
            public void onSuccess(){status("Buscando salas cercanas por Wi-Fi Direct…");}
            public void onFailure(int code){failSetup("Búsqueda Wi-Fi Direct fallida ("+code+"). Comprueba Wi-Fi, ubicación/Dispositivos cercanos y vuelve a intentar.");}
        });}catch(SecurityException ex){failSetup("Permiso Wi-Fi Direct denegado. Actívalo y vuelve a intentar.");}
    }
    private void scheduleWifiRescan(){
        if(wifiRescan==null)wifiRescan=new Runnable(){@Override public void run(){
            if(!open)return;
            if(!connecting&&!chooserShown)discoverWifiPeers();
            wifiHandler.postDelayed(this,4000);
        }};
        wifiHandler.removeCallbacks(wifiRescan);wifiHandler.postDelayed(wifiRescan,4000);
    }
    private void failSetup(String message){
        status(message);
        if(open && localSlot<0)disconnect();
    }
    private void connectPeer(WifiP2pDevice peer){
        WifiP2pConfig cfg=new WifiP2pConfig();cfg.deviceAddress=peer.deviceAddress;cfg.wps.setup=WpsInfo.PBC;
        try{wifi.connect(channel,cfg,new WifiP2pManager.ActionListener(){
            public void onSuccess(){status("Enlazando con "+peer.deviceName+"…");}
            public void onFailure(int code){chooserShown=false;status("Enlace rechazado ("+code+"). Sigue buscando o elige otra sala.");}
        });}catch(SecurityException ex){failSetup("Permiso Wi-Fi Direct denegado. Actívalo y vuelve a intentar.");}
    }
    void hostBluetooth() throws IOException {
        BluetoothManager manager=(BluetoothManager)room.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
        if(adapter==null || !adapter.isEnabled())throw new IOException("Activa Bluetooth antes de crear la sala.");
        try{
            room.startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,300));
            io.execute(()->{try{
                BluetoothServerSocket listener=adapter.listenUsingRfcommWithServiceRecord("Golden Balloon Native",SERVICE);
                btServer=listener;
                if(!open){quietly(listener);return;}
                status("Sala Bluetooth abierta. Esperando jugador 2…");
                BluetoothSocket accepted=listener.accept();
                if(!open){quietly(accepted);return;}
                bindBluetooth(accepted,0);
            }catch(IOException | SecurityException ex){lost(ex);}});
        }catch(SecurityException ex){throw new IOException("Concede el permiso Bluetooth.",ex);}
    }
    void joinBluetooth() throws IOException {
        BluetoothManager manager=(BluetoothManager)room.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
        if(adapter==null || !adapter.isEnabled())throw new IOException("Activa Bluetooth antes de entrar.");
        try{
            // V4.9: antes solo se listaban los teléfonos ya emparejados y, si
            // no había ninguno, la sala moría con un error. Ahora el selector
            // muestra los emparejados y va añadiendo los que se descubren
            // cerca en directo; al elegir uno se enlaza y se conecta.
            final ArrayList<BluetoothDevice> devices=new ArrayList<>(adapter.getBondedDevices());
            final ArrayAdapter<String> adapterList=new ArrayAdapter<>(room,android.R.layout.simple_list_item_1);
            for(BluetoothDevice d:devices)adapterList.add(deviceLabel(d,true));
            final AlertDialog[] dialogHolder=new AlertDialog[1];
            final BroadcastReceiver[] receiverHolder=new BroadcastReceiver[1];
            Runnable cleanup=()->{
                try{adapter.cancelDiscovery();}catch(SecurityException ignored){}
                if(receiverHolder[0]!=null)try{room.unregisterReceiver(receiverHolder[0]);}catch(RuntimeException ignored){}
                receiverHolder[0]=null;
            };
            receiverHolder[0]=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent intent){
                if(!open)return;
                if(BluetoothDevice.ACTION_FOUND.equals(intent.getAction())){
                    BluetoothDevice found=intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if(found==null)return;
                    for(BluetoothDevice d:devices)if(d.getAddress().equals(found.getAddress()))return;
                    devices.add(found);adapterList.add(deviceLabel(found,false));adapterList.notifyDataSetChanged();
                }
            }};
            IntentFilter filter=new IntentFilter(BluetoothDevice.ACTION_FOUND);
            if(Build.VERSION.SDK_INT>=33)room.registerReceiver(receiverHolder[0],filter,Context.RECEIVER_NOT_EXPORTED);
            else room.registerReceiver(receiverHolder[0],filter);
            dialogHolder[0]=new AlertDialog.Builder(room).setTitle("Elegir teléfono anfitrión · buscando cerca…")
                .setAdapter(adapterList,(d,index)->{
                    BluetoothDevice target=devices.get(index);cleanup.run();
                    io.execute(()->{try{
                        BluetoothSocket socket=target.createRfcommSocketToServiceRecord(SERVICE);
                        socket.connect();if(!open){quietly(socket);return;}bindBluetooth(socket,1);
                    }catch(IOException | SecurityException ex){lost(ex);}});
                })
                .setNegativeButton("Cancelar",(d,w)->cleanup.run())
                .setOnDismissListener(d->cleanup.run())
                .show();
            if(devices.isEmpty())status("Buscando teléfonos Bluetooth cercanos… deja el otro teléfono en «Crear · Bluetooth», visible.");
            adapter.startDiscovery();
        }catch(SecurityException ex){throw new IOException("Concede el permiso Bluetooth.",ex);}
    }
    private static String deviceLabel(BluetoothDevice device,boolean bonded){
        String name;try{name=device.getName();}catch(SecurityException ex){name=null;}
        if(name==null||name.trim().isEmpty())name=device.getAddress();
        return bonded?name:name+" · cercano";
    }
    @Override public void close(){disconnect();}
    void disconnect(){
        if(!open)return;
        open=false;stopNative();
        if(wifiRescan!=null)wifiHandler.removeCallbacks(wifiRescan);
        setMenuConnected(false);
        quietly(connection);quietly(server);quietly(btServer);
        if(receiver!=null)try{room.unregisterReceiver(receiver);}catch(RuntimeException ignored){}
        io.shutdownNow();if(ownsWifiGroup && wifi!=null && channel!=null)try{wifi.removeGroup(channel,new WifiP2pManager.ActionListener(){public void onSuccess(){}public void onFailure(int reason){}});}catch(RuntimeException ignored){}
        if(current==this)current=null;
    }
}
