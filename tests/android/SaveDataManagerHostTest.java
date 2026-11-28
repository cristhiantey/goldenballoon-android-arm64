package org.goldenballoon.mobile;

import android.content.Context;
import java.io.*;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Exercises actual SaveDataManager ZIP/transaction logic with minimal host stubs. */
public final class SaveDataManagerHostTest {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static void write(File f, String value) throws IOException {
        File parent=f.getParentFile(); if(parent!=null&&!parent.exists()&&!parent.mkdirs())throw new IOException("mkdir failed");
        Files.write(f.toPath(),value.getBytes(StandardCharsets.UTF_8));
    }
    private static String read(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8); }
    private static byte[] zip(String path, String value) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(bytes)){
            z.putNextEntry(new ZipEntry(path));z.write(value.getBytes(StandardCharsets.UTF_8));z.closeEntry();
        }
        return bytes.toByteArray();
    }
    private static byte[] zipManyEntries(int count) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(bytes)){
            for(int i=0;i<count;i++){
                z.putNextEntry(new ZipEntry(String.format(java.util.Locale.ROOT,"f%04d.dat",i)));
                z.write(1);z.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
    private static void rejectedWithoutMutation(SaveDataManager manager, File root, byte[] data, String expectedText) throws Exception {
        String before=read(new File(root,"saves/current.dat"));
        try { manager.importZip(new ByteArrayInputStream(data)); throw new AssertionError("Expected rejected import: "+expectedText); }
        catch(IOException expected) { require(expected.getMessage()!=null, "rejection should explain the error"); }
        require(before.equals(read(new File(root,"saves/current.dat"))), "failed import changed the original save");
        require(!new File(root,"escape.dat").exists(), "ZIP traversal escaped the staging directory");
    }
    private static void invokeRecovery(SaveDataManager manager, File root) throws Exception {
        Method recover=SaveDataManager.class.getDeclaredMethod("recoverImportTransaction",File.class,File.class,File.class);
        recover.setAccessible(true);
        recover.invoke(manager,new File(root,"saves.import.old"),new File(root,"saves.import.rejected"),new File(root,"saves.import.state"));
    }
    public static void main(String[] args) throws Exception {
        File root=Files.createTempDirectory("gb-save-manager-test").toFile();
        try {
            Context context=new Context(root);SaveDataManager manager=new SaveDataManager(context);
            File saves=new File(root,"saves");saves.mkdirs();write(new File(saves,"current.dat"),"original-save");

            String message=manager.importZip(new ByteArrayInputStream(zip("new.dat","imported-save")));
            require(message.contains("importado y validado"),"valid ZIP was not accepted");
            require("imported-save".equals(read(new File(saves,"new.dat"))),"imported data differs");
            require(!new File(saves,"current.dat").exists(),"replace should publish the imported tree");
            require(!new File(root,"saves.import.old").exists()&&!new File(root,"saves.import.state").exists(),"completed transaction left backup/journal behind");

            ByteArrayOutputStream exported=new ByteArrayOutputStream();manager.exportZip(exported);
            boolean found=false;try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(exported.toByteArray()))){ZipEntry e;while((e=in.getNextEntry())!=null){if(e.getName().equals("new.dat")){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[100];int n;while((n=in.read(buf))!=-1)b.write(buf,0,n);found="imported-save".equals(b.toString("UTF-8"));}}}
            require(found,"exported ZIP did not round-trip the save file");

            deleteTree(saves);saves.mkdirs();write(new File(saves,"current.dat"),"preserve-me");
            rejectedWithoutMutation(manager,root,zip("../escape.dat","unsafe"),"traversal");
            rejectedWithoutMutation(manager,root,new byte[0],"empty ZIP");
            rejectedWithoutMutation(manager,root,zipManyEntries(513),"entry limit");

            message=manager.importZip(new ByteArrayInputStream(zip("saves/legacy.dat","legacy-save")));
            require(message.contains("importado y validado"),"legacy saves/ wrapper rejected");
            require("legacy-save".equals(read(new File(saves,"legacy.dat"))),"legacy wrapper was not normalized");

            // Simulate a crash after moving the old tree to backup and publishing
            // an uncommitted candidate. Recovery must prefer the original backup.
            deleteTree(saves);saves.mkdirs();write(new File(saves,"candidate.dat"),"uncommitted");
            File backup=new File(root,"saves.import.old");backup.mkdirs();write(new File(backup,"original.dat"),"pre-transaction");
            write(new File(root,"saves.import.state"),"prepared\n");
            invokeRecovery(manager,root);
            require("pre-transaction".equals(read(new File(saves,"original.dat"))),"interrupted transaction did not restore the original save");
            require(!new File(saves,"candidate.dat").exists(),"uncommitted candidate was not discarded");
            require(!backup.exists()&&!new File(root,"saves.import.state").exists(),"recovery left stale transaction files");

            // A durable committed marker must keep the validated new tree and
            // retire its old backup rather than rolling the successful import back.
            deleteTree(saves);saves.mkdirs();write(new File(saves,"committed.dat"),"committed-data");
            backup.mkdirs();write(new File(backup,"old.dat"),"old-data");write(new File(root,"saves.import.state"),"committed\n");
            invokeRecovery(manager,root);
            require("committed-data".equals(read(new File(saves,"committed.dat"))),"committed data was rolled back");
            require(!backup.exists()&&!new File(root,"saves.import.state").exists(),"committed recovery left stale transaction files");
            System.out.println("SaveDataManager host tests: PASS (import/export, traversal rejection, empty ZIP, 512-entry bound, legacy wrapper, interrupted rollback, committed recovery)");
        } finally { deleteTree(root); }
    }
    private static void deleteTree(File f){if(f==null||!f.exists())return;if(f.isDirectory()){File[] list=f.listFiles();if(list!=null)for(File c:list)deleteTree(c);}f.delete();}
}
