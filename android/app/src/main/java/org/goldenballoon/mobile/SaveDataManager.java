package org.goldenballoon.mobile;

import android.content.Context;
import android.os.*;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Low-overhead progress/save-data checkpoints. This intentionally snapshots
 * the game's persistent save files, not live emulator RAM. */
final class SaveDataManager {
    private final Context context;
    private final File saves, root, latest;
    private HandlerThread thread;
    private Handler worker;
    private volatile boolean enabled;
    private volatile int intervalSeconds=30;
    private long observed=-1, stable=-1;

    SaveDataManager(Context c){context=c.getApplicationContext();saves=new File(c.getFilesDir(),"saves");root=new File(c.getFilesDir(),"quick-saves");latest=new File(root,"latest");}
    synchronized void configure(boolean on,int seconds){
        enabled=on;intervalSeconds=Math.max(15,Math.min(300,seconds));
        if(on&&thread==null){thread=new HandlerThread("GB-quick-save",android.os.Process.THREAD_PRIORITY_BACKGROUND);thread.start();worker=new Handler(thread.getLooper());worker.post(scanTask);}
        if(!on&&worker!=null)worker.removeCallbacks(scanTask);
        if(on&&worker!=null){worker.removeCallbacks(scanTask);worker.post(scanTask);}
    }
    synchronized void shutdown(){enabled=false;if(worker!=null)worker.removeCallbacksAndMessages(null);if(thread!=null)thread.quitSafely();thread=null;worker=null;}
    private final Runnable scanTask=new Runnable(){public void run(){
        if(!enabled)return;try{
            long sig=signature(saves);
            if(sig!=0&&sig==observed&&sig!=stable){checkpointNow();stable=sig;}
            observed=sig;
        }catch(Exception ignored){}
        if(enabled&&worker!=null)worker.postDelayed(this,intervalSeconds*1000L);
    }};
    private long signature(File f){
        if(!f.exists())return 0;long h=1469598103934665603L;ArrayDeque<File> q=new ArrayDeque<>();q.add(f);int n=0;
        while(!q.isEmpty()&&n++<512){File x=q.removeFirst();h=(h^x.getName().hashCode())*1099511628211L;h=(h^x.length())*1099511628211L;h=(h^x.lastModified())*1099511628211L;if(x.isDirectory()){File[] a=x.listFiles();if(a!=null){Arrays.sort(a,Comparator.comparing(File::getName));Collections.addAll(q,a);}}}return h;
    }
    synchronized String checkpointNow() throws IOException{
        if(!root.exists()&&!root.mkdirs())throw new IOException("No se pudo crear el directorio de guardado rápido.");
        if(!saves.exists())throw new IOException("Todavía no existe Save Data para guardar.");
        File tmp=new File(root,"latest.tmp"),old=new File(root,"latest.old");deleteTree(tmp);copyTree(saves,tmp);
        deleteTree(old);if(latest.exists()&&!latest.renameTo(old))throw new IOException("No se pudo rotar el guardado anterior.");
        if(!tmp.renameTo(latest)){if(old.exists())old.renameTo(latest);throw new IOException("No se pudo publicar el guardado rápido.");}
        deleteTree(old);stable=observed=signature(saves);return "Guardado rápido actualizado.";
    }
    synchronized boolean hasLatest(){return latest.isDirectory();}
    synchronized String restoreLatest() throws IOException{
        if(!latest.isDirectory())throw new IOException("No hay un guardado rápido para restaurar.");
        File tmp=new File(context.getFilesDir(),"saves.restore.tmp"),backup=new File(context.getFilesDir(),"saves.restore.old");deleteTree(tmp);copyTree(latest,tmp);deleteTree(backup);
        if(saves.exists()&&!saves.renameTo(backup))throw new IOException("No se pudo preparar la restauración.");
        if(!tmp.renameTo(saves)){if(backup.exists())backup.renameTo(saves);throw new IOException("No se pudo restaurar Save Data.");}
        deleteTree(backup);stable=observed=signature(saves);return "Save Data restaurado.";
    }
    synchronized void exportZip(OutputStream output)throws IOException{
        if(!saves.exists())throw new IOException("No existe Save Data para exportar.");
        try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(output))){zipTree(z,saves,"");}
    }
    synchronized String importZip(InputStream input)throws IOException{
        File tmp=new File(context.getFilesDir(),"saves.import.tmp");
        File backup=new File(context.getFilesDir(),"saves.import.old");
        File rejected=new File(context.getFilesDir(),"saves.import.rejected");
        File transaction=new File(context.getFilesDir(),"saves.import.state");
        recoverImportTransaction(backup,rejected,transaction);
        deleteTree(tmp);
        if(!tmp.mkdirs())throw new IOException("No se pudo preparar la importación.");
        byte[] buf=new byte[32768];long total=0;int entries=0,files=0;
        java.util.HashSet<String> seen=new java.util.HashSet<>();
        try(ZipInputStream z=new ZipInputStream(new BufferedInputStream(input))){
            ZipEntry e;
            while((e=z.getNextEntry())!=null){
                if(++entries>512)throw new IOException("El ZIP contiene demasiadas entradas (máximo 512).");
                String name=e.getName().replace('\\','/');
                if(name.equals("saves/")||name.equals("saves")){z.closeEntry();continue;}
                if(name.startsWith("saves/"))name=name.substring("saves/".length());
                if(name.isEmpty()||name.startsWith("/")||name.matches("^[A-Za-z]:.*")||name.indexOf('\u0000')>=0)
                    throw new IOException("El ZIP contiene una ruta absoluta o vacía.");
                String normalized=name;
                while(normalized.endsWith("/"))normalized=normalized.substring(0,normalized.length()-1);
                if(normalized.isEmpty())throw new IOException("El ZIP contiene una ruta inválida.");
                for(String part:normalized.split("/"))if(part.isEmpty()||part.equals(".")||part.equals(".."))
                    throw new IOException("El ZIP contiene una ruta no segura.");
                String canonicalKey=normalized;
                if(!seen.add(canonicalKey))throw new IOException("El ZIP contiene rutas duplicadas: "+normalized);
                File out=new File(tmp,normalized);String rootPath=tmp.getCanonicalPath()+File.separator;
                if(!out.getCanonicalPath().startsWith(rootPath))throw new IOException("Ruta inválida en el ZIP.");
                if(e.isDirectory()){
                    if(out.exists()&&!out.isDirectory())throw new IOException("El ZIP mezcla archivo y carpeta: "+normalized);
                    if(!out.exists()&&!out.mkdirs())throw new IOException("No se pudo crear una carpeta del Save Data.");
                    z.closeEntry();continue;
                }
                File parent=out.getParentFile();
                if(parent!=null&&!parent.exists()&&!parent.mkdirs())throw new IOException("No se pudo crear una carpeta del Save Data.");
                if(out.exists()&&out.isDirectory())throw new IOException("El ZIP intenta escribir sobre una carpeta: "+normalized);
                try(FileOutputStream f=new FileOutputStream(out)){
                    int n;while((n=z.read(buf))!=-1){
                        total+=n;if(total>64L*1024*1024)throw new IOException("Save Data supera 64 MiB.");
                        f.write(buf,0,n);
                    }
                    f.getFD().sync();
                }
                files++;
                z.closeEntry();
            }
        }catch(IOException ex){deleteTree(tmp);throw ex;}
        catch(RuntimeException ex){deleteTree(tmp);throw new IOException("El ZIP contiene una entrada no válida.",ex);}
        if(files==0||total==0){deleteTree(tmp);throw new IOException("El ZIP no contiene archivos de guardado con datos. La partida actual no se modificó.");}
        try {
            validateSaveTree(tmp);
        } catch(IOException ex) {
            deleteTree(tmp);
            throw ex;
        }

        // Keep the original save directory intact until the extracted tree has
        // been renamed into place and passed a second integrity check. The
        // journal differentiates an interrupted transaction from a completed
        // import whose old backup could not yet be removed.
        try { writeImportState(transaction,"prepared"); }
        catch(IOException ex) { deleteTree(tmp); throw ex; }
        if(saves.exists()&&!saves.renameTo(backup)){
            clearImportState(transaction);deleteTree(tmp);
            throw new IOException("No se pudo preparar el Save Data actual; no se reemplazó.");
        }
        if(!tmp.renameTo(saves)){
            boolean restored=!backup.exists()||backup.renameTo(saves);
            deleteTree(tmp);
            if(restored)clearImportState(transaction);
            throw new IOException(restored?"No se pudo publicar el Save Data importado. Se conservó el original.":"No se pudo publicar el Save Data importado y no se pudo restaurar automáticamente el original; el respaldo se conserva.");
        }
        try{
            validateSaveTree(saves);
            long importedSignature=signature(saves);
            if(importedSignature==0)throw new IOException("El guardado importado no superó la validación final.");
        }catch(IOException ex){
            boolean restored=false;
            if(backup.exists()){
                if(saves.renameTo(rejected)){
                    if(!backup.renameTo(saves))throw new IOException("Falló la validación y no se pudo restaurar automáticamente el guardado anterior; el respaldo se conserva.",ex);
                    restored=true;
                } else throw new IOException("Falló la validación y no se pudo aislar la importación; el respaldo se conserva.",ex);
            }else { deleteTree(saves); restored=true; }
            deleteTree(rejected);
            if(restored)clearImportState(transaction);
            throw new IOException("El archivo importado no superó la validación final. La partida anterior se restauró.",ex);
        }
        // A durable commit marker means the new tree passed final validation.
        // If the marker cannot be persisted, roll back rather than report success.
        try { writeImportState(transaction,"committed"); }
        catch(IOException ex){
            if(backup.exists()){
                if(!saves.renameTo(rejected)||!backup.renameTo(saves))
                    throw new IOException("No se pudo confirmar la importación ni restaurar el original; ambos directorios se conservan.",ex);
                deleteTree(rejected);clearImportState(transaction);
                throw new IOException("No se pudo confirmar el estado de la importación; se restauró la partida anterior.",ex);
            }
            // This was the first save import and no old save directory existed.
            // Keep the structurally validated files, but do not report success.
            throw new IOException("El archivo importado pasó la validación estructural, pero no se pudo persistir la confirmación. Revisa el guardado antes de continuar.",ex);
        }
        deleteTree(backup);
        if(backup.exists())throw new IOException("La importación se validó, pero no se pudo limpiar el respaldo anterior. Se conserva el registro de transacción para recuperar de forma segura.");
        deleteTree(rejected);clearImportState(transaction);
        stable=observed=signature(saves);
        return "Save Data importado y validado correctamente ("+files+" archivos, "+total+" bytes).";
    }
    private void recoverImportTransaction(File backup,File rejected,File transaction)throws IOException{
        boolean journalPresent=transaction.exists()||new File(transaction.getPath()+".bak").exists();
        String state=readImportState(transaction);
        if("committed".equals(state)){
            if(!saves.isDirectory()){
                if(backup.exists()&&backup.renameTo(saves)){clearImportState(transaction);return;}
                throw new IOException("La importación anterior se marcó como confirmada, pero el directorio final falta; se conserva el respaldo.");
            }
            try { validateSaveTree(saves); }
            catch(IOException corrupt){
                if(!backup.exists())throw new IOException("El último guardado confirmado no valida y no hay respaldo disponible.",corrupt);
                deleteTree(rejected);
                if(!saves.renameTo(rejected)||!backup.renameTo(saves))
                    throw new IOException("El último guardado confirmado no valida; no se pudo restaurar el respaldo.",corrupt);
                deleteTree(rejected);clearImportState(transaction);return;
            }
            deleteTree(backup);
            if(backup.exists())throw new IOException("No se pudo limpiar el respaldo de una importación ya confirmada; se conserva para no perder datos.");
            clearImportState(transaction);return;
        }
        if(journalPresent){
            if(backup.exists()){
                deleteTree(rejected);
                if(saves.exists()&&!saves.renameTo(rejected))throw new IOException("Importación interrumpida: no se pudo aislar el directorio nuevo; el respaldo se conserva.");
                if(!backup.renameTo(saves)){
                    if(rejected.exists())rejected.renameTo(saves);
                    throw new IOException("Importación interrumpida: no se pudo restaurar el guardado original.");
                }
                deleteTree(rejected);clearImportState(transaction);return;
            }
            if(saves.isDirectory()){clearImportState(transaction);return;}
            throw new IOException("Importación interrumpida sin guardado actual ni respaldo: no se modificó ningún otro archivo.");
        }
        // Unjournaled backup is ambiguous: preserve both copies instead of
        // deleting one based on a guess. This also safely handles hand-crafted
        // files left over by an older development build.
        if(backup.exists()&&saves.exists())
            throw new IOException("Se encontraron Save Data y un respaldo de importación sin registro de transacción. Se conservan ambos; exporta los dos antes de continuar.");
        if(backup.exists()&&!saves.exists()&&!backup.renameTo(saves))
            throw new IOException("Se encontró un respaldo pendiente, pero no se pudo restaurar; el respaldo se conserva.");
    }

    private static String readImportState(File transaction){
        try(FileInputStream in=new AtomicFile(transaction).openRead();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[128];int n;while((n=in.read(buf))!=-1&&out.size()<1024)out.write(buf,0,Math.min(n,1024-out.size()));
            return out.toString("UTF-8").trim();
        }catch(FileNotFoundException ex){return "";}
        catch(Exception ex){return transaction.exists()||new File(transaction.getPath()+".bak").exists()?"unknown":"";}
    }

    private static void writeImportState(File transaction,String state)throws IOException{
        AtomicFile file=new AtomicFile(transaction);FileOutputStream out=null;
        try{out=file.startWrite();out.write(state.getBytes(java.nio.charset.StandardCharsets.UTF_8));out.write('\n');out.getFD().sync();file.finishWrite(out);}
        catch(IOException ex){if(out!=null)file.failWrite(out);throw ex;}
    }

    private static void clearImportState(File transaction){new AtomicFile(transaction).delete();}

    private static void validateSaveTree(File directory)throws IOException{
        if(directory==null||!directory.isDirectory())throw new IOException("El guardado extraído no es un directorio válido.");
        ArrayDeque<File> pending=new ArrayDeque<>();pending.add(directory);int files=0;long bytes=0;
        String rootPath=directory.getCanonicalPath()+File.separator;
        while(!pending.isEmpty()){
            File item=pending.removeFirst();
            if(item.isDirectory()){
                File[] children=item.listFiles();if(children==null)throw new IOException("No se pudo leer una carpeta del guardado.");
                Arrays.sort(children,Comparator.comparing(File::getName));Collections.addAll(pending,children);
            }else if(item.isFile()){
                if(!item.getCanonicalPath().startsWith(rootPath))throw new IOException("Un archivo del guardado sale del directorio de destino.");
                files++;bytes+=item.length();if(files>512||bytes>64L*1024*1024)throw new IOException("El guardado excede los límites permitidos.");
            }else throw new IOException("El guardado contiene una entrada que no es archivo ni carpeta.");
        }
        if(files==0||bytes==0)throw new IOException("El directorio no contiene datos de guardado válidos.");
    }
    private static void zipTree(ZipOutputStream z,File dir,String prefix)throws IOException{File[] list=dir.listFiles();if(list==null)return;Arrays.sort(list,Comparator.comparing(File::getName));byte[] b=new byte[32768];for(File f:list){String name=prefix+f.getName();if(f.isDirectory()){z.putNextEntry(new ZipEntry(name+"/"));z.closeEntry();zipTree(z,f,name+"/");}else{z.putNextEntry(new ZipEntry(name));try(FileInputStream in=new FileInputStream(f)){int n;while((n=in.read(b))!=-1)z.write(b,0,n);}z.closeEntry();}}}
    private static void copyTree(File src,File dst)throws IOException{if(src.isDirectory()){if(!dst.exists()&&!dst.mkdirs())throw new IOException("No se pudo crear "+dst.getName());File[] list=src.listFiles();if(list!=null)for(File f:list)copyTree(f,new File(dst,f.getName()));}else{File parent=dst.getParentFile();if(!parent.exists()&&!parent.mkdirs())throw new IOException("No se pudo crear carpeta destino.");try(InputStream in=new FileInputStream(src);OutputStream out=new FileOutputStream(dst)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}}}
    private static void deleteTree(File f){if(f==null||!f.exists())return;if(f.isDirectory()){File[] list=f.listFiles();if(list!=null)for(File c:list)deleteTree(c);}f.delete();}
}
