package org.goldenballoon.mobile;

import android.content.Context;
import android.os.StatFs;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reversible legacy XDelta installer. ROM source stays read-only; patched images live in private working storage. */
final class LegacyModManager {
    static final String REQUIRED_US11_SHA256="7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf";
    static final String REQUIRED_US10_SHA1="0cb115d8716dbbc2922fda38e533b9fe63bb9670";
    static final String BUILD_US10="us.v77", BUILD_US11="us.v80";
    static final String ROM_REQUIREMENT="ROM base Diddy Kong Racing US 1.0 o US 1.1 sin cabecera, exactamente 12 MiB y huella limpia verificada";
    private static final long ROM_BYTES=12L*1024L*1024L;
    private static final long MAX_ROM_BYTES=64L*1024L*1024L;
    private static final long MIN_US10_ROM_BYTES=0x00AC9630L;
    private static final long MIN_US11_ROM_BYTES=0x00B8CFD0L;
    private static final long MAX_PATCH_BYTES=64L*1024L*1024L;
    private static final long MAX_PACKAGE_BYTES=256L*1024L*1024L;
    private static final int MAX_ZIP_ENTRIES=1024, MAX_CHAIN_PATCHES=32;
    private static final Pattern SAFE_ID=Pattern.compile("[A-Za-z0-9_-]{1,100}");

    static final class Installed {
        final String id,title,version,baseBuild,outputSha256,patchSha256;
        final File metadata,patch,output;
        Installed(String i,String t,String v,String b,String o,String p,File m,File x,File r){id=i;title=t;version=v;baseBuild=b;outputSha256=o;patchSha256=p;metadata=m;patch=x;output=r;}
    }
    private static final class BaseSpec {
        final String build;
        final boolean declared;
        BaseSpec(String value){this(value,false);}
        BaseSpec(String value,boolean declared){build=value;this.declared=declared;}
    }
    private LegacyModManager() {}
    static File root(Context c){return new File(c.getFilesDir(),"legacy-mods");}

    /**
     * ROM library: every clean version the player imports or finds by
     * scanning is kept separately (roms/us.v77.rom, us.v80.rom, pal.v80.rom)
     * so a Legacy mod can always decode against the exact base it declares,
     * even while another version is the active game.rom. That is what makes
     * US 1.0 mods installable for a US 1.1 player who also owns the 1.0
     * copy: the patch is applied to its real base and runs on the matching
     * engine profile, never forced onto the wrong revision.
     */
    static File romLibraryDir(Context c){return new File(c.getFilesDir(),"roms");}
    static File libraryRomFile(Context c,String build){
        if(build==null)return null;
        return new File(romLibraryDir(c),build+".rom");
    }
    /** Verified library ROM for a build, or null. Fingerprint-checked. */
    static File libraryRom(Context c,String build){
        File f=libraryRomFile(c,build);
        return f!=null&&build.equals(identifyCleanRom(f))?f:null;
    }
    /** Builds present in the library (existence + size; verified on use). */
    static java.util.Set<String> storedRomBuilds(Context c){
        java.util.Set<String> builds=new java.util.HashSet<>();
        for(String build:new String[]{BUILD_US10,BUILD_US11,RomBuildInfo.EU11}){
            File f=libraryRomFile(c,build);
            if(f!=null&&f.isFile()&&f.length()==ROM_BYTES)builds.add(build);
        }
        return builds;
    }
    /** Keep a verified clean ROM in the library under its build name. */
    static void storeRomInLibrary(Context c,File romFile,String build){
        if(romFile==null||build==null||!build.equals(identifyCleanRom(romFile)))return;
        try{
            File dir=romLibraryDir(c);
            if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())return;
            File dest=libraryRomFile(c,build);
            if(dest.getCanonicalFile().equals(romFile.getCanonicalFile()))return;
            File tmp=new File(dir,"."+build+".part");
            copyFile(romFile,tmp,ROM_BYTES);
            if(!build.equals(identifyCleanRom(tmp))){tmp.delete();return;}
            if(!tmp.renameTo(dest)){tmp.delete();}
        }catch(Exception ignored){}
    }
    /**
     * The clean base file for a build: the active game.rom when it matches,
     * otherwise the library copy. Null when the player does not have that
     * version stored yet.
     */
    static File resolveBaseRomFile(Context c,String build){
        if(build==null)return null;
        File active=new File(c.getFilesDir(),"game.rom");
        if(build.equals(identifyCleanRom(active)))return active;
        return libraryRom(c,build);
    }
    private static File installedDir(Context c){return new File(root(c),"installed");}
    private static File activeMarker(Context c){return new File(root(c),"active.json");}
    static String requirementDetails(){return ROM_REQUIREMENT+". Cada versión limpia que importas o encuentras escaneando queda guardada en la biblioteca de ROMs, y cada mod se aplica sobre la base exacta que declara (US 1.0 o US 1.1), aunque estés jugando con la otra versión. El resultado XDelta puede tener tamaño variable (hasta 64 MiB, límite del cartucho N64) siempre que su cabecera identifique Diddy Kong Racing, conserve la revisión base y la tabla maestra de recursos apunte únicamente a bytes presentes; la ROM base limpia sigue exigiendo 12 MiB exactos. Se reconocen VCDIFF/XDelta por firma interna (.xdelta, .xdelta3, .xd3, .vcdiff, .vcd, .delta, .patch o extensión arbitraria). Los ZIP sin rom-base.json heredan game.rom solo tras verificar tamaño, huella y estructura; un rom-base.json explícito debe coincidir. Para una cadena se exige patches.txt/patches.manifest; varios parches sin manifiesto se muestran como variantes independientes. La ROM original permanece intacta.";}

    static Installed prepare(Context context,File candidate,String id,String title,String version,String expectedSha) throws IOException {
        return prepare(context,candidate,id,title,version,expectedSha,null);
    }

    /** selectedPatchEntry is used only for ZIPs containing independent alternatives without a chain manifest. */
    static Installed prepare(Context context,File candidate,String id,String title,String version,String expectedSha,String selectedPatchEntry) throws IOException {
        if(candidate==null||!candidate.isFile())throw new IOException("El parche no existe.");
        boolean isZip=isZipFile(candidate), isXdelta=hasVcdiffMagic(candidate);
        if(!isZip&&!isXdelta)throw new IOException("El archivo no es un ZIP válido ni un parche XDelta/VCDIFF. Se admiten archivos .xdelta, .xdelta3, .xd3, .vcdiff, .vcd y .delta por su firma interna.");
        if(candidate.length()<4||candidate.length()>(isZip?MAX_PACKAGE_BYTES:MAX_PATCH_BYTES))throw new IOException("El paquete supera el límite seguro (ZIP 256 MiB; parche individual 64 MiB).");
        if(!SAFE_ID.matcher(id==null?"":id).matches())id="local_"+hashString(candidate.getName()).substring(0,20);
        // The active game.rom may be any admitted version (or none yet).
        // The mod itself declares which clean base it needs — rom-base.json
        // first, then the VCDIFF application header — and that base is
        // resolved from the active ROM or the ROM library, so a US 1.0 mod
        // installs for a US 1.1 player who also stored the 1.0 copy.
        File activeRomFile=new File(context.getFilesDir(),"game.rom");
        String activeBuild=identifyCleanRom(activeRomFile);
        if(BUILD_US10.equals(activeBuild)||BUILD_US11.equals(activeBuild)||RomBuildInfo.EU11.equals(activeBuild))
            storeRomInLibrary(context,activeRomFile,activeBuild);

        File dir=installedDir(context);
        if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())throw new IOException("No se pudo crear el almacenamiento privado de mods Legacy.");
        String packageDigest=sha256(candidate);
        if(expectedSha!=null&&!expectedSha.isEmpty()&&!expectedSha.equalsIgnoreCase(packageDigest))throw new IOException("La huella SHA-256 del parche/ZIP no coincide con el manifiesto verificado.");
        String key=SAFE_ID.matcher(id).matches()?id:"local_"+hashString(id).substring(0,20);
        String patchName=key+(isZip?".zip":".xdelta");
        File patchOut=new File(dir,patchName), romOut=new File(dir,key+".rom"), metaOut=new File(dir,key+".json");
        File patchPart=new File(dir,"."+key+".package.part"), romPart=new File(dir,"."+key+".rom.part");
        boolean outputCollision=patchOut.exists()||romOut.exists()||metaOut.exists();
        List<File> extracted=new ArrayList<>(), chain=new ArrayList<>(), intermediates=new ArrayList<>();
        try {
            if(outputCollision)throw new IOException("Este mod Legacy ya está instalado. Elimínalo desde la pestaña Legacy antes de instalar otra versión con el mismo ID; la anterior no se sobrescribe automáticamente.");
            long needed=ROM_BYTES+MAX_ROM_BYTES+candidate.length()+32L*1024L*1024L;
            if(new StatFs(dir.getAbsolutePath()).getAvailableBytes()<needed)throw new IOException("No hay espacio suficiente para el paquete, los pasos temporales y una salida XDelta de hasta 64 MiB.");
            if(isZip){
                chain.addAll(extractXdeltaChain(candidate,dir,extracted,selectedPatchEntry));
                if(chain.isEmpty())throw new IOException("El ZIP no contiene parches VCDIFF/XDelta válidos.");
            }else{
                if(selectedPatchEntry!=null)throw new IOException("La selección de una variante solo se aplica a paquetes ZIP.");
                validateXdeltaMagic(candidate);
                chain.add(candidate);
            }
            if(chain.size()>MAX_CHAIN_PATCHES)throw new IOException("La cadena supera el máximo de "+MAX_CHAIN_PATCHES+" parches XDelta.");
            // A VCDIFF application header can explicitly name baserom.<build>.
            // Treat that declaration as the patch's expected base and pin every
            // step to it; the clean ROM digest and optional ZIP manifest must agree.
            String headerBuild=null;
            for(File step:chain){
                String declared=buildFromVcdiffApplicationHeader(step);
                if(declared==null)continue;
                if(headerBuild!=null&&!headerBuild.equals(declared))
                    throw new IOException("La cadena VCDIFF mezcla revisiones base ("+baseLabel(headerBuild)+" y "+baseLabel(declared)+"). Se canceló antes de modificar la ROM.");
                headerBuild=declared;
            }
            BaseSpec manifestSpec=isZip?readBaseSpec(candidate,activeBuild):null;
            if(headerBuild!=null&&manifestSpec!=null&&manifestSpec.declared&&!headerBuild.equals(manifestSpec.build))
                throw new IOException("El encabezado VCDIFF declara baserom."+headerBuild+", pero rom-base.json declara "+manifestSpec.build+". Revisión base incompatible; no se aplicó el parche.");
            String wantedBuild=manifestSpec!=null&&manifestSpec.declared?manifestSpec.build
                :headerBuild!=null?headerBuild:activeBuild;
            if(!BUILD_US10.equals(wantedBuild)&&!BUILD_US11.equals(wantedBuild))
                throw new IOException("Falta una ROM limpia US 1.0 o US 1.1 de 12 MiB para aplicar este mod. Impórtala o búscala en el almacenamiento desde el launcher; quedará guardada en la biblioteca de ROMs.");
            File source=resolveBaseRomFile(context,wantedBuild);
            if(source==null)
                throw new IOException("Este mod necesita la ROM "+baseLabel(wantedBuild)+" como base y todavía no la tienes guardada. En el launcher pulsa «BUSCAR ROM EN EL ALMACENAMIENTO», elige la carpeta donde está tu copia "+romBuildShort(wantedBuild)+" y quedará en la biblioteca; después este mod se instala aunque juegues con otra versión. No se aplicó ningún parche.");
            String romError=LauncherActivity.nativeValidate(source.getAbsolutePath());
            if(romError!=null)throw new IOException("La ROM base no supera la validación de estructura, huella y tabla de recursos: "+romError);
            String sourceBuild=wantedBuild;
            BaseSpec baseSpec=new BaseSpec(wantedBuild,true);
            String sourceHash=sha256NormalizedRom(source);
            String sourceSha1=sourceBuild.equals(BUILD_US10)?sha1NormalizedRom(source):"";
            String expectedBuild=wantedBuild;
            File current=source;
            for(int i=0;i<chain.size();i++){
                File next=(i==chain.size()-1)?romPart:new File(dir,"."+key+".chain-"+i+".rom.tmp");
                intermediates.add(next);
                delete(next);
                String error=LegacyDelta.nativeApplyXdelta(current.getAbsolutePath(),chain.get(i).getAbsolutePath(),next.getAbsolutePath(),i>0,expectedBuild);
                if(error!=null)throw new IOException("Falló el paso "+(i+1)+" de "+chain.size()+" ("+chain.get(i).getName()+"): "+error);
                if(!next.isFile()||!isRuntimeRomSize(next.length(),expectedBuild))
                    throw new IOException("El paso "+(i+1)+" no produjo una ROM DKR de tamaño admisible (revisión "+baseLabel(expectedBuild)+", máximo 64 MiB y alineación de 4 bytes); cadena cancelada.");
                if(current!=source&&current!=next){delete(current);intermediates.remove(current);}
                current=next;
            }
            String outputHash=sha256NormalizedRom(romPart);
            copyFile(candidate,patchPart,isZip?MAX_PACKAGE_BYTES:MAX_PATCH_BYTES);
            if(!patchPart.renameTo(patchOut))throw new IOException("No se pudo confirmar atómicamente el paquete validado.");
            if(!romPart.renameTo(romOut))throw new IOException("No se pudo confirmar atómicamente la ROM validada.");
            JSONObject meta=new JSONObject();
            meta.put("schema",3);meta.put("id",key);meta.put("title",clean(title,200));meta.put("version",clean(version,80));
            meta.put("patchName",patchName);meta.put("patchSha256",packageDigest);meta.put("outputSha256",outputHash);
            meta.put("baseRomBuild",baseSpec.build);meta.put("baseRomSha256",sourceHash);
            if(baseSpec.build.equals(BUILD_US10))meta.put("baseRomSha1",sourceSha1);
            meta.put("baseSha256",sourceHash);meta.put("chainLength",chain.size());meta.put("createdAt",System.currentTimeMillis());
            writeAtomic(metaOut,meta.toString(2));
            return new Installed(key,clean(title,200),clean(version,80),baseSpec.build,outputHash,packageDigest,metaOut,patchOut,romOut);
        } catch(Exception ex) {
            delete(patchPart);delete(romPart);
            if(!outputCollision&&!metaOut.exists()){delete(patchOut);delete(romOut);}
            if(ex instanceof IOException)throw(IOException)ex;
            throw new IOException("No se pudo preparar el parche Legacy: "+ex.getMessage(),ex);
        } finally {
            for(File f:extracted)delete(f);
            for(File f:intermediates)if(f!=romOut)delete(f);
        }
    }

    /**
     * Inspect a selected package by its bytes before attempting any decode.
     * File extensions are deliberately ignored: Android document providers
     * frequently rename files, while ZIP entries may live in nested folders.
     * The decoder remains the authority for source-ROM compatibility.
     */
    static String describePackage(File file,String selectedPatchEntry) throws IOException {
        if(file==null||!file.isFile())throw new IOException("El paquete XDelta no existe o no se puede leer.");
        if(hasVcdiffMagic(file)){
            if(file.length()>MAX_PATCH_BYTES)throw new IOException("El parche VCDIFF ocupa "+sizeLabel(file.length())+"; el límite seguro por parche es 64 MiB.");
            String hint;try(InputStream in=new BufferedInputStream(new FileInputStream(file))){hint=sourceHint(readVcdiffApplicationHeader(in));}
            return "VCDIFF/RFC 3284 · parche individual · "+sizeLabel(file.length())+hint;
        }
        if(!isZipFile(file)){
            throw new IOException("No se detectó una firma ZIP ni VCDIFF (D6 C3 C4 00). La extensión .xdelta no garantiza el formato: puede ser un archivo truncado, otro formato delta o un parche antiguo incompatible.");
        }
        if(file.length()>MAX_PACKAGE_BYTES)throw new IOException("El ZIP supera el límite seguro de 256 MiB.");
        try(ZipFile zip=new ZipFile(file)){
            List<String> patches=new ArrayList<>();
            Map<String,ZipEntry> byName=new java.util.LinkedHashMap<>();
            boolean manifest=false;long patchBytes=0;int total=0;
            java.util.Enumeration<? extends ZipEntry> entries=zip.entries();
            while(entries.hasMoreElements()){
                ZipEntry entry=entries.nextElement();
                if(++total>MAX_ZIP_ENTRIES)throw new IOException("El ZIP Legacy supera 1024 entradas.");
                safeZipPath(entry.getName());if(entry.isDirectory())continue;
                String lower=entry.getName().toLowerCase(Locale.ROOT);
                if(lower.equals("patches.txt")||lower.equals("patches.manifest"))manifest=true;
                boolean named=isPatchCandidateName(entry.getName());
                boolean signature=hasVcdiffMagic(zip,entry);
                if(named||signature){
                    if(entry.getSize()>MAX_PATCH_BYTES)throw new IOException("Un parche supera 64 MiB: "+entry.getName());
                    if(!signature)throw new IOException("El archivo "+entry.getName()+" parece un parche por su extensión, pero no contiene la firma VCDIFF válida D6 C3 C4 00.");
                    if(byName.put(entry.getName(),entry)!=null)throw new IOException("El ZIP repite la ruta de parche "+entry.getName()+".");
                    patches.add(entry.getName());
                    if(entry.getSize()>0)patchBytes+=entry.getSize();
                }
            }
            if(patches.isEmpty())throw new IOException("El ZIP no contiene ningún parche VCDIFF/XDelta válido. Se revisaron las entradas por contenido, no solo por extensión.");
            if(patches.size()>MAX_CHAIN_PATCHES)throw new IOException("El ZIP supera el máximo seguro de 32 parches.");
            if(selectedPatchEntry!=null){
                if(manifest)throw new IOException("El ZIP declara una cadena ordenada en patches.txt; no se puede seleccionar un paso aislado.");
                ZipEntry selected=byName.get(selectedPatchEntry);
                if(selected==null)throw new IOException("La variante seleccionada ya no está presente en el ZIP.");
                String hint;try(InputStream in=new BufferedInputStream(zip.getInputStream(selected))){hint=sourceHint(readVcdiffApplicationHeader(in));}
                return "ZIP · variante elegida · VCDIFF/RFC 3284 · "+sizeLabel(selected.getSize())+hint;
            }
            if(manifest)return "ZIP · cadena explícita de "+patches.size()+" pasos · "+sizeLabel(patchBytes);
            if(patches.size()>1)return "ZIP · "+patches.size()+" variantes VCDIFF independientes · "+sizeLabel(patchBytes)+" en total · se elegirá una, no se encadenarán";
            ZipEntry only=byName.get(patches.get(0));String hint;
            try(InputStream in=new BufferedInputStream(zip.getInputStream(only))){hint=sourceHint(readVcdiffApplicationHeader(in));}
            return "ZIP · 1 parche VCDIFF/RFC 3284 · "+sizeLabel(patchBytes)+hint;
        }catch(java.util.zip.ZipException ex){
            throw new IOException("El archivo comienza como ZIP, pero su directorio está dañado o incompleto.",ex);
        }
    }

    /** Read only the bounded VCDIFF file header; the native decoder performs full validation. */
    private static String readVcdiffApplicationHeader(InputStream in) throws IOException {
        if(in.read()!=0xd6||in.read()!=0xc3||in.read()!=0xc4||in.read()!=0)return null;
        int indicator=in.read();if(indicator<0||(indicator&~0x07)!=0)return null;
        if((indicator&0x01)!=0&&in.read()<0)return null; // secondary-compressor identifier
        if((indicator&0x02)!=0)return null; // custom code table: leave interpretation to xdelta3
        if((indicator&0x04)==0)return null;
        long length=readVcdiffVarint(in);if(length<0||length>64*1024)return null;
        byte[] bytes=new byte[(int)length];int offset=0;
        while(offset<bytes.length){int n=in.read(bytes,offset,bytes.length-offset);if(n<0)return null;offset+=n;}
        return new String(bytes,java.nio.charset.StandardCharsets.UTF_8);
    }
    private static long readVcdiffVarint(InputStream in) throws IOException {
        long value=0;
        for(int i=0;i<5;i++){
            int b=in.read();if(b<0)return -1;
            if(value>(Long.MAX_VALUE>>>7))return -1;
            value=(value<<7)|(b&0x7f);
            if((b&0x80)==0)return value;
        }
        return -1;
    }
    private static String buildFromVcdiffApplicationHeader(File patch)throws IOException{
        String header;
        try(InputStream in=new BufferedInputStream(new FileInputStream(patch))){
            header=readVcdiffApplicationHeader(in);
        }
        if(header==null||header.isEmpty())return null;
        String lower=header.toLowerCase(Locale.ROOT).replace('\\','/');
        String declared=null;
        java.util.regex.Matcher baseMatcher=Pattern.compile("baserom\\.([a-z0-9]+\\.v\\d+)").matcher(lower);
        while(baseMatcher.find()){
            String value=baseMatcher.group(1);
            if(declared!=null&&!declared.equals(value))
                throw new IOException("El encabezado VCDIFF contiene más de una revisión baserom incompatible.");
            declared=value;
        }
        java.util.regex.Matcher expectedMatcher=Pattern.compile("expected[_ -]?build\\s*[:=]\\s*([a-z0-9]+\\.v\\d+)").matcher(lower);
        while(expectedMatcher.find()){
            String value=expectedMatcher.group(1);
            if(declared!=null&&!declared.equals(value))
                throw new IOException("expected_build y baserom declaran revisiones distintas en la cabecera VCDIFF.");
            declared=value;
        }
        if(BUILD_US10.equals(declared))return BUILD_US10;
        if(BUILD_US11.equals(declared))return BUILD_US11;
        if(declared!=null)
            throw new IOException("El parche declara la revisión base "+declared+" no admitida; solo se permiten us.v77 y us.v80 (US 1.0/1.1).");
        return null;
    }

    private static String sourceHint(String applicationHeader){
        if(applicationHeader==null||applicationHeader.isEmpty())return " · revisión base por confirmar mediante la ROM y el decoder";
        // xdelta3's common application header stores output/source names separated by //. 
        // Treat it as a hint only; filenames are not cryptographic evidence.
        int separator=applicationHeader.lastIndexOf("//");
        String source=separator>=0?applicationHeader.substring(separator+2):applicationHeader;
        String lower=source.toLowerCase(Locale.ROOT).replace('\\','/');
        if(lower.contains("us.v77")||lower.matches(".*\\bv?1[._ -]?0\\b.*"))
            return " · metadatos del archivo apuntan a DKR US 1.0 (orientativo; se verifica por huella)";
        if(lower.contains("us.v80")||lower.matches(".*\\bv?1[._ -]?1\\b.*"))
            return " · metadatos del archivo apuntan a DKR US 1.1 (orientativo; se verifica por huella)";
        if(lower.contains("diddy kong racing")||lower.contains("dkr"))
            return " · metadatos identifican Diddy Kong Racing; la revisión se confirmará por huella";
        return " · la cabecera no identifica una base DKR verificable; el decoder debe confirmarla";
    }

    private static String sizeLabel(long bytes){
        if(bytes>=1024L*1024L)return String.format(Locale.ROOT,"%.2f MiB",bytes/(1024.0*1024.0));
        if(bytes>=1024L)return String.format(Locale.ROOT,"%.1f KiB",bytes/1024.0);
        return bytes+" bytes";
    }

    static boolean looksLikeXdeltaPackage(File file){
        if(file==null||!file.isFile()||file.length()<4)return false;
        if(hasVcdiffMagic(file))return file.length()<=MAX_PATCH_BYTES;
        if(!isZipFile(file)||file.length()>MAX_PACKAGE_BYTES)return false;
        try(ZipFile z=new ZipFile(file)){
            int count=0,total=0;java.util.Enumeration<? extends ZipEntry> entries=z.entries();
            while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();if(++total>MAX_ZIP_ENTRIES)return false;if(e.isDirectory())continue;safeZipPath(e.getName());
                if(isPatchCandidateName(e.getName())||hasVcdiffMagic(z,e)){if(e.getSize()>MAX_PATCH_BYTES)return false;if(++count>MAX_CHAIN_PATCHES)return false;}
            }
            return count>=1;
        }catch(Exception ex){return false;}
    }

    /**
     * Return independent ZIP variants which need an explicit user choice.
     * An explicit patches.txt/patches.manifest always takes precedence and
     * represents an ordered chain, never a set of alternatives.
     */
    static List<String> listPatchOptions(File archive)throws IOException{
        if(!isZipFile(archive))return Collections.emptyList();
        try(ZipFile z=new ZipFile(archive)){
            List<String> names=new ArrayList<>();boolean manifest=false;int total=0;
            java.util.Enumeration<? extends ZipEntry> entries=z.entries();
            while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();if(++total>MAX_ZIP_ENTRIES)throw new IOException("El ZIP Legacy supera 1024 entradas.");
                safeZipPath(e.getName());if(e.isDirectory())continue;
                String lower=e.getName().toLowerCase(Locale.ROOT);
                if(lower.equals("patches.txt")||lower.equals("patches.manifest"))manifest=true;
                if(isPatchCandidateName(e.getName())||hasVcdiffMagic(z,e)){
                    if(e.getSize()>MAX_PATCH_BYTES)throw new IOException("Un parche supera 64 MiB: "+e.getName());
                    if(!hasVcdiffMagic(z,e))throw new IOException("El archivo "+e.getName()+" tiene extensión de parche, pero no contiene una cabecera VCDIFF válida.");
                    if(names.contains(e.getName()))throw new IOException("El ZIP repite la ruta de parche "+e.getName()+".");
                    names.add(e.getName());
                }
            }
            if(manifest||names.size()<2)return Collections.emptyList();
            names.sort(LegacyModManager::compareNatural);
            return Collections.unmodifiableList(names);
        }
    }

    private static boolean isPatchCandidateName(String name){
        String lower=name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".xdelta")||lower.endsWith(".xdelta3")||lower.endsWith(".xd3")||lower.endsWith(".vcdiff")||lower.endsWith(".vcd")||lower.endsWith(".delta")||lower.endsWith(".patch");
    }
    private static boolean hasVcdiffMagic(File file){
        if(file==null||!file.isFile()||file.length()<4)return false;
        try(InputStream in=new FileInputStream(file)){return hasVcdiffMagic(in);}catch(IOException ex){return false;}
    }
    private static boolean hasVcdiffMagic(ZipFile zip,ZipEntry entry)throws IOException{
        if(entry==null||entry.isDirectory()||entry.getSize()==0)return false;
        try(InputStream in=zip.getInputStream(entry)){return hasVcdiffMagic(in);}
    }
    private static boolean hasVcdiffMagic(InputStream in)throws IOException{
        return in.read()==0xd6&&in.read()==0xc3&&in.read()==0xc4&&in.read()==0;
    }
    private static boolean isZipFile(File file){
        if(file==null||!file.isFile()||file.length()<4)return false;
        try(InputStream in=new FileInputStream(file)){
            int a=in.read(),b=in.read(),c=in.read(),d=in.read();
            return a=='P'&&b=='K'&&((c==3&&d==4)||(c==5&&d==6)||(c==7&&d==8));
        }catch(IOException ex){return false;}
    }

    static List<Installed> list(Context context){
        File dir=installedDir(context);File[] metas=dir.listFiles((d,n)->n.toLowerCase(Locale.ROOT).endsWith(".json"));
        if(metas==null)return Collections.emptyList();List<Installed> result=new ArrayList<>();
        for(File f:metas){try{JSONObject j=new JSONObject(readSmall(f));String id=j.optString("id","");if(!SAFE_ID.matcher(id).matches())continue;
            String patchName=j.optString("patchName",id+".xdelta");if(!patchName.equals(id+".xdelta")&&!patchName.equals(id+".zip"))continue;
            String baseBuild=j.optString("baseRomBuild",REQUIRED_US11_SHA256.equalsIgnoreCase(j.optString("baseSha256",""))?BUILD_US11:"");
            if(!BUILD_US10.equals(baseBuild)&&!BUILD_US11.equals(baseBuild))continue;
            File patch=new File(dir,patchName),rom=new File(dir,id+".rom");if(!patch.isFile()||!rom.isFile()||!isRuntimeRomSize(rom.length(),baseBuild))continue;
            String outputSha=j.optString("outputSha256","");if(!outputSha.equalsIgnoreCase(sha256NormalizedRom(rom)))continue;
            if(!j.optString("patchSha256","").equalsIgnoreCase(sha256(patch)))continue;
            result.add(new Installed(id,j.optString("title",id),j.optString("version",""),baseBuild,outputSha,j.optString("patchSha256",""),f,patch,rom));
        }catch(Exception ignored){}}
        result.sort(Comparator.comparing(a->a.title.toLowerCase(Locale.ROOT)));return result;
    }

    static File activeRom(Context context){
        File marker=activeMarker(context);if(!marker.isFile())return null;
        try {
            JSONObject j=new JSONObject(readSmall(marker));String id=j.optString("id","");
            String baseBuild=j.optString("baseRomBuild",REQUIRED_US11_SHA256.equalsIgnoreCase(j.optString("baseSha256",""))?BUILD_US11:"");
            if(!SAFE_ID.matcher(id).matches()||(!BUILD_US10.equals(baseBuild)&&!BUILD_US11.equals(baseBuild)))return null;
            File original=resolveBaseRomFile(context,baseBuild);if(original==null)return null;
            String originalHash=sha256NormalizedRom(original);
            if(!originalHash.equalsIgnoreCase(j.optString("baseRomSha256",j.optString("baseSha256",""))))return null;
            if(baseBuild.equals(BUILD_US10)&&!sha1NormalizedRom(original).equalsIgnoreCase(j.optString("baseRomSha1","")))return null;
            File dir=installedDir(context);File out=new File(dir,id+".rom"),meta=new File(dir,id+".json");
            if(!out.getCanonicalFile().getParentFile().equals(dir.getCanonicalFile())||!out.isFile()||!isRuntimeRomSize(out.length(),baseBuild))return null;
            JSONObject metaJson=new JSONObject(readSmall(meta));String hash=metaJson.optString("outputSha256","");
            if(!hash.matches("[0-9a-fA-F]{64}")||!hash.equalsIgnoreCase(j.optString("outputSha256",""))||!hash.equalsIgnoreCase(sha256NormalizedRom(out)))return null;
            String metaBuild=metaJson.optString("baseRomBuild",REQUIRED_US11_SHA256.equalsIgnoreCase(metaJson.optString("baseSha256",""))?BUILD_US11:"");
            if(!baseBuild.equals(metaBuild)||!originalHash.equalsIgnoreCase(metaJson.optString("baseRomSha256",metaJson.optString("baseSha256",""))))return null;
            if(baseBuild.equals(BUILD_US10)&&!sha1NormalizedRom(original).equalsIgnoreCase(metaJson.optString("baseRomSha1","")))return null;
            return out;
        }catch(Exception ex){return null;}
    }

    /**
     * Return the fingerprint-verified base revision used for engine selection.
     * Active Legacy output is never fingerprinted as a clean ROM; its verified
     * marker binds it back to the clean source revision instead.
     */
    static String selectedRomBuild(Context context) {
        File source = new File(context.getFilesDir(), "game.rom");
        File active = activeRom(context);
        if (active != null) {
            File marker = activeMarker(context);
            try {
                String build = new JSONObject(readSmall(marker)).optString("baseRomBuild", "");
                if (BUILD_US10.equals(build) || BUILD_US11.equals(build)) return build;
            } catch (Exception ignored) { }
            return null;
        }
        return identifyCleanRom(source);
    }

    /**
     * Identify a clean DKR ROM by fingerprint, whatever its byte order
     * (.z64/.v64/.n64): returns us.v77, us.v80 or pal.v80, or null when the
     * file is not an admitted clean 12 MiB ROM. Used by the storage scan
     * and version selector; never trusts the file name.
     */
    static String identifyCleanRom(File source) {
        try {
            if (source == null || !source.isFile() || source.length() != ROM_BYTES) return null;
            String sha256 = sha256NormalizedRom(source);
            if (REQUIRED_US11_SHA256.equalsIgnoreCase(sha256)) return BUILD_US11;
            if ("584d59412b3a8c675f5569516a0406128028929e31544490a4dbc3ab16a038b9".equalsIgnoreCase(sha256)) return RomBuildInfo.EU11;
            if (REQUIRED_US10_SHA1.equalsIgnoreCase(sha1NormalizedRom(source))) return BUILD_US10;
        } catch (IOException ignored) { }
        return null;
    }

    static boolean isActive(Context context,String id){File active=activeRom(context);if(active==null)return false;File p=activeMarker(context);if(!p.isFile())return false;try{return id.equals(new JSONObject(readSmall(p)).optString("id",""));}catch(Exception ex){return false;}}
    static void activate(Context context,Installed mod)throws IOException {
        File source=resolveBaseRomFile(context,mod.baseBuild);
        if(source==null)throw new IOException("Falta la ROM base "+baseLabel(mod.baseBuild)+" en la biblioteca; búscala en el almacenamiento desde el launcher. No se activó el parche.");
        String baseHash=sha256NormalizedRom(source);
        String baseSha1=mod.baseBuild.equals(BUILD_US10)?sha1NormalizedRom(source):"";
        if(!mod.output.isFile()||!mod.outputSha256.equalsIgnoreCase(sha256NormalizedRom(mod.output)))throw new IOException("La salida temporal ha cambiado; vuelve a preparar el mod.");
        JSONObject j=new JSONObject();try{j.put("schema",3);j.put("id",mod.id);j.put("baseRomBuild",mod.baseBuild);j.put("baseRomSha256",baseHash);j.put("baseSha256",baseHash);if(mod.baseBuild.equals(BUILD_US10))j.put("baseRomSha1",baseSha1);j.put("outputSha256",mod.outputSha256);j.put("activatedAt",System.currentTimeMillis());writeAtomic(activeMarker(context),j.toString(2));}
        catch(org.json.JSONException ex){throw new IOException("No se pudo guardar la activación Legacy.",ex);}
    }
    static void deactivate(Context context)throws IOException{File marker=activeMarker(context);if(marker.exists()&&!marker.delete())throw new IOException("No se pudo desactivar el parche; la ROM temporal se conserva.");}
    static void remove(Context context,Installed mod)throws IOException {
        boolean active=isActive(context,mod.id);
        File marker=activeMarker(context);
        String priorActivation=active&&marker.isFile()?readSmall(marker):null;
        if(active)deactivate(context);
        File backupDir=new File(root(context),"backups");if(!backupDir.isDirectory()&&!backupDir.mkdirs()&&!backupDir.isDirectory()){
            if(priorActivation!=null)writeAtomic(marker,priorActivation);
            throw new IOException("No se pudo crear el respaldo Legacy.");
        }
        File stamp=new File(backupDir,mod.id+"-"+System.currentTimeMillis());if(!stamp.mkdirs()){
            if(priorActivation!=null)writeAtomic(marker,priorActivation);
            throw new IOException("No se pudo preparar la copia de seguridad.");
        }
        File[] originals={mod.patch,mod.output,mod.metadata};
        File[] backups={new File(stamp,mod.patch.getName()),new File(stamp,mod.output.getName()),new File(stamp,mod.metadata.getName())};
        int moved=0;
        try {
            for(int i=0;i<originals.length;i++){
                if(!originals[i].isFile())throw new IOException("Falta un archivo de la instalación Legacy; no se completó la retirada.");
                if(!originals[i].renameTo(backups[i]))throw new IOException("No se pudo respaldar "+originals[i].getName()+"; se intentará restaurar la instalación.");
                moved++;
            }
        } catch(IOException failure) {
            IOException rollbackFailure=null;
            for(int i=moved-1;i>=0;i--){if(backups[i].exists()&&!backups[i].renameTo(originals[i]))rollbackFailure=new IOException("No se pudo revertir el movimiento de "+originals[i].getName());}
            if(priorActivation!=null){try{writeAtomic(marker,priorActivation);}catch(IOException ex){rollbackFailure=ex;}}
            File[] remaining=stamp.listFiles();if(remaining!=null&&remaining.length==0)stamp.delete();
            if(rollbackFailure!=null)throw new IOException(failure.getMessage()+" Además, falló la recuperación: "+rollbackFailure.getMessage(),failure);
            throw failure;
        }
    }

    /** ZIP root manifest: explicitly pins a chain to one known clean base build. */
    private static BaseSpec readBaseSpec(File zip,String detectedBuild)throws IOException{
        try(ZipFile z=new ZipFile(zip)){
            ZipEntry spec=null;java.util.Enumeration<? extends ZipEntry> entries=z.entries();int total=0;
            while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();if(++total>MAX_ZIP_ENTRIES)throw new IOException("El ZIP Legacy supera 1024 entradas.");
                safeZipPath(e.getName());
                if(!e.isDirectory()&&e.getName().equalsIgnoreCase("rom-base.json")){
                    if(spec!=null)throw new IOException("El ZIP contiene más de un rom-base.json.");
                    spec=e;
                }
            }
            if(spec==null){
                if(!BUILD_US10.equals(detectedBuild)&&!BUILD_US11.equals(detectedBuild))
                    throw new IOException("No hay una ROM base US 1.0/US 1.1 verificada para inferir el origen del ZIP.");
                return new BaseSpec(detectedBuild); // Old packs inherit the fingerprint-verified imported ROM.
            }
            if(spec.getSize()>64*1024)throw new IOException("rom-base.json supera 64 KiB.");
            String text;try(InputStream in=z.getInputStream(spec)){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(b.size()+n>64*1024)throw new IOException("rom-base.json supera 64 KiB.");b.write(buf,0,n);}text=new String(b.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);}
            JSONObject j;try{j=new JSONObject(text);}catch(org.json.JSONException ex){throw new IOException("rom-base.json no contiene JSON válido.",ex);}
            if(j.optInt("schema",0)!=1)throw new IOException("rom-base.json requiere schema=1.");
            String build=j.optString("baseRomBuild","");
            if(BUILD_US10.equals(build)){
                if(!REQUIRED_US10_SHA1.equalsIgnoreCase(j.optString("baseRomSha1","")))throw new IOException("La base US 1.0 requiere el SHA-1 oficial exacto en baseRomSha1.");
                return new BaseSpec(BUILD_US10,true);
            }
            if(BUILD_US11.equals(build)){
                if(!REQUIRED_US11_SHA256.equalsIgnoreCase(j.optString("baseRomSha256","")))throw new IOException("La base US 1.1 requiere el SHA-256 oficial exacto en baseRomSha256.");
                return new BaseSpec(BUILD_US11,true);
            }
            throw new IOException("baseRomBuild no admitido. Usa us.v77 (US 1.0) o us.v80 (US 1.1); PAL/Japón requieren adaptadores separados.");
        }
    }

    private static String cleanRomBuild(File f)throws IOException{
        String sha256=sha256NormalizedRom(f);
        if(REQUIRED_US11_SHA256.equalsIgnoreCase(sha256))return BUILD_US11;
        String sha1=sha1NormalizedRom(f);
        if(REQUIRED_US10_SHA1.equalsIgnoreCase(sha1))return BUILD_US10;
        return null;
    }
    private static String baseLabel(String build){return BUILD_US10.equals(build)?"Diddy Kong Racing US 1.0 (us.v77)":"Diddy Kong Racing US 1.1 (us.v80)";}
    private static String romBuildShort(String build){return BUILD_US10.equals(build)?"US 1.0":"US 1.1";}

    private static List<File> extractXdeltaChain(File zip,File tempDir,List<File> cleanup,String selectedPatchEntry)throws IOException{
        try(ZipFile z=new ZipFile(zip)){
            java.util.Enumeration<? extends ZipEntry> entries=z.entries();
            List<String> names=new ArrayList<>();Map<String,ZipEntry> byName=new java.util.LinkedHashMap<>();
            ZipEntry manifest=null;int total=0;
            while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();
                if(++total>MAX_ZIP_ENTRIES)throw new IOException("El ZIP Legacy supera 1024 entradas.");
                safeZipPath(e.getName());if(e.isDirectory())continue;
                String lower=e.getName().toLowerCase(Locale.ROOT);
                if(lower.equals("patches.txt")||lower.equals("patches.manifest")){
                    if(manifest!=null)throw new IOException("El ZIP contiene más de un manifiesto de cadena.");
                    manifest=e;
                }
                if(isPatchCandidateName(e.getName())||hasVcdiffMagic(z,e)){
                    if(e.getSize()>MAX_PATCH_BYTES)throw new IOException("Un parche supera 64 MiB: "+e.getName());
                    if(!hasVcdiffMagic(z,e))throw new IOException("El archivo "+e.getName()+" no contiene una cabecera VCDIFF/XDelta válida.");
                    if(byName.put(e.getName(),e)!=null)throw new IOException("El ZIP repite la ruta de parche "+e.getName()+".");
                    names.add(e.getName());
                }
            }
            if(names.isEmpty())throw new IOException("El ZIP no contiene parches VCDIFF/XDelta válidos.");
            if(names.size()>MAX_CHAIN_PATCHES)throw new IOException("El ZIP supera el máximo de 32 parches.");
            List<String> ordered=new ArrayList<>();
            if(manifest!=null){
                if(selectedPatchEntry!=null)throw new IOException("Este ZIP declara una cadena ordenada en patches.txt; importa la cadena completa, no una variante suelta.");
                String text;
                try(InputStream in=z.getInputStream(manifest)){
                    ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;
                    while((n=in.read(buffer))!=-1){if(bytes.size()+n>64*1024)throw new IOException("El manifiesto de parches supera 64 KiB.");bytes.write(buffer,0,n);}
                    text=new String(bytes.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
                }
                for(String line:text.split("\\r?\\n")){
                    String name=line.trim();if(name.isEmpty()||name.startsWith("#"))continue;
                    safeZipPath(name);
                    if(!byName.containsKey(name))throw new IOException("El manifiesto solicita un parche que no existe: "+name);
                    if(ordered.contains(name))throw new IOException("El manifiesto repite el parche "+name);
                    ordered.add(name);
                }
                if(ordered.size()!=names.size())throw new IOException("El manifiesto debe enumerar todos los parches VCDIFF exactamente una vez.");
            }else if(selectedPatchEntry!=null){
                if(!byName.containsKey(selectedPatchEntry))throw new IOException("La variante seleccionada ya no está presente en el ZIP: "+selectedPatchEntry);
                ordered.add(selectedPatchEntry);
            }else if(names.size()==1){
                ordered.add(names.get(0));
            }else{
                throw new IOException("El ZIP contiene "+names.size()+" parches independientes y no incluye patches.txt. No se encadenarán automáticamente para evitar aplicar una variante sobre otra. Selecciona el parche que quieres instalar.");
            }
            List<File> result=new ArrayList<>();int index=0;
            for(String name:ordered){
                ZipEntry e=byName.get(name);File out=new File(tempDir,".chain-extract-"+System.nanoTime()+"-"+(index++)+".xdelta");cleanup.add(out);
                long read=0;
                try(InputStream in=new BufferedInputStream(z.getInputStream(e));FileOutputStream stream=new FileOutputStream(out)){
                    byte[] buffer=new byte[64*1024];int n;
                    while((n=in.read(buffer))!=-1){read+=n;if(read>MAX_PATCH_BYTES)throw new IOException("El parche extraído supera 64 MiB: "+name);stream.write(buffer,0,n);}
                    stream.getFD().sync();
                }
                validateXdeltaMagic(out);result.add(out);
            }
            return result;
        }
    }
    private static int compareNatural(String a,String b){
        int i=0,j=0;while(i<a.length()&&j<b.length()){char ca=a.charAt(i),cb=b.charAt(j);if(Character.isDigit(ca)&&Character.isDigit(cb)){int ia=i,jb=j;while(ia<a.length()&&Character.isDigit(a.charAt(ia)))ia++;while(jb<b.length()&&Character.isDigit(b.charAt(jb)))jb++;String na=a.substring(i,ia).replaceFirst("^0+(?!$)",""),nb=b.substring(j,jb).replaceFirst("^0+(?!$)","");if(na.length()!=nb.length())return Integer.compare(na.length(),nb.length());int cmp=na.compareTo(nb);if(cmp!=0)return cmp;i=ia;j=jb;}else{int cmp=Character.compare(Character.toLowerCase(ca),Character.toLowerCase(cb));if(cmp!=0)return cmp;i++;j++;}}return Integer.compare(a.length(),b.length());
    }
    private static void validateXdeltaMagic(File f)throws IOException{if(!f.isFile()||f.length()<4||f.length()>MAX_PATCH_BYTES)throw new IOException("Parche .xdelta vacío, truncado o de más de 64 MiB.");try(InputStream in=new FileInputStream(f)){if(in.read()!=0xd6||in.read()!=0xc3||in.read()!=0xc4||in.read()!=0)throw new IOException("La firma VCDIFF del parche no coincide con XDelta: "+f.getName());}}
    private static void safeZipPath(String name)throws IOException{String normalized=name.replace('\\','/');while(normalized.endsWith("/"))normalized=normalized.substring(0,normalized.length()-1);if(normalized.isEmpty()||normalized.startsWith("/")||normalized.indexOf('\0')>=0)throw new IOException("Ruta ZIP Legacy no válida.");for(String p:normalized.split("/"))if(p.equals("..")||p.equals(".")||p.isEmpty())throw new IOException("El ZIP Legacy contiene una ruta insegura.");if(normalized.indexOf(':')>=0)throw new IOException("El ZIP Legacy contiene una ruta absoluta.");}
    private static void copyFile(File src,File dst,long max)throws IOException{try(InputStream in=new BufferedInputStream(new FileInputStream(src));FileOutputStream out=new FileOutputStream(dst)){byte[] b=new byte[64*1024];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>max)throw new IOException("Archivo demasiado grande.");out.write(b,0,n);}out.getFD().sync();}}
    /** Hash the canonical z64 representation in bounded chunks; never rewrite or duplicate the whole ROM. */
    static String sha256NormalizedRom(File f)throws IOException{return digestNormalizedRom(f,"SHA-256");}
    static String sha1NormalizedRom(File f)throws IOException{return digestNormalizedRom(f,"SHA-1");}
    private static boolean isRuntimeRomSize(long size,String build){
        long min=BUILD_US10.equals(build)?MIN_US10_ROM_BYTES:
                 BUILD_US11.equals(build)?MIN_US11_ROM_BYTES:Long.MAX_VALUE;
        return size>=min&&size<=MAX_ROM_BYTES&&(size&3L)==0L;
    }
    private static String digestNormalizedRom(File f,String algorithm)throws IOException{
        if(f==null||!f.isFile()||!isRuntimeRomSize(f.length(),BUILD_US10))
            throw new IOException("La imagen DKR debe estar entre el final de recursos de US 1.0 y 64 MiB, alineada a 4 bytes.");
        final long expected=f.length();
        final byte[] buffer=new byte[64*1024];
        final MessageDigest digest;
        try{digest=MessageDigest.getInstance(algorithm);}catch(java.security.NoSuchAlgorithmException ex){throw new IOException(algorithm+" no disponible.",ex);}
        try(InputStream in=new BufferedInputStream(new FileInputStream(f))){
            long total=0;boolean orderKnown=false;int order=0; // 0=z64, 1=v64, 2=n64
            while(total<expected){
                int used=0,n;
                while(used<buffer.length&&used<expected-total&&(n=in.read(buffer,used,(int)Math.min(buffer.length-used,expected-total-used)))!=-1){
                    if(n==0)continue;used+=n;
                }
                if(used==0)break;
                if((used&3)!=0)throw new IOException("La ROM terminó en medio de una palabra de 4 bytes.");
                if(!orderKnown){
                    int a=buffer[0]&255,b=buffer[1]&255,c=buffer[2]&255,d=buffer[3]&255;
                    if(a==0x80&&b==0x37&&c==0x12&&d==0x40)order=0;
                    else if(a==0x37&&b==0x80&&c==0x40&&d==0x12)order=1;
                    else if(a==0x40&&b==0x12&&c==0x37&&d==0x80)order=2;
                    else throw new IOException("La ROM no tiene magic z64, v64 ni n64 reconocido.");
                    orderKnown=true;
                }
                if(order==1){for(int i=0;i<used;i+=2){byte t=buffer[i];buffer[i]=buffer[i+1];buffer[i+1]=t;}}
                else if(order==2){for(int i=0;i<used;i+=4){byte t=buffer[i];buffer[i]=buffer[i+3];buffer[i+3]=t;t=buffer[i+1];buffer[i+1]=buffer[i+2];buffer[i+2]=t;}}
                digest.update(buffer,0,used);total+=used;
            }
            if(total!=expected||in.read()!=-1)throw new IOException("No se pudo leer la imagen ROM completa.");
            if(!orderKnown)throw new IOException("La ROM no contiene una cabecera N64 completa.");
            return hex(digest.digest());
        }finally{java.util.Arrays.fill(buffer,(byte)0);}
    }
    static String sha256(File f)throws IOException{try{MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[128*1024];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}return hex(d.digest());}catch(java.security.NoSuchAlgorithmException ex){throw new IOException("SHA-256 no disponible.",ex);}}
    private static String hashString(String v){try{MessageDigest d=MessageDigest.getInstance("SHA-256");return hex(d.digest(v.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(Exception ex){return "local";}}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
    private static void writeAtomic(File target,String text)throws IOException{File tmp=new File(target.getParentFile(),target.getName()+".tmp");try(FileOutputStream out=new FileOutputStream(tmp)){out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));out.flush();out.getFD().sync();}if(target.exists()&&!target.delete()){delete(tmp);throw new IOException("No se pudo sustituir el manifiesto del mod.");}if(!tmp.renameTo(target)){delete(tmp);throw new IOException("No se pudo guardar el manifiesto del mod.");}}
    private static String readSmall(File f)throws IOException{if(!f.isFile()||f.length()>256*1024)throw new IOException("Manifiesto Legacy inválido.");try(InputStream in=new FileInputStream(f)){java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();byte[] q=new byte[4096];int n;while((n=in.read(q))!=-1)b.write(q,0,n);return new String(b.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);}}
    private static String clean(String s,int max){if(s==null)return "";s=s.replace('\0',' ').trim();return s.length()>max?s.substring(0,max):s;}
    private static void delete(File f){if(f!=null&&f.exists())f.delete();}
}
