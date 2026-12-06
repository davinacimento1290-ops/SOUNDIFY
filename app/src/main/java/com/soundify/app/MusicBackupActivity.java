package com.soundify.app;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** User-controlled, checksum-verified export/import for the private music vault. */
public final class MusicBackupActivity extends Activity {
    public static final String ACTION_RESTORED = "com.soundify.app.MUSIC_BACKUP_RESTORED";
    private static final int REQUEST_EXPORT = 8101;
    private static final int REQUEST_IMPORT = 8102;
    private static final long MAX_BACKUP_BYTES = LocalMusicVault.MAX_BYTES;
    private static final String PREFS = "soundify_music";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ProgressDialog progress;
    private String operation = "export";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        operation = getIntent() == null ? "export" : getIntent().getStringExtra("mode");
        if (!"import".equals(operation)) operation = "export";
        final boolean importing = "import".equals(operation);
        final int requestCode = importing ? REQUEST_IMPORT : REQUEST_EXPORT;
        Intent picker = new Intent(importing
            ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_CREATE_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        if (importing) {
            // A wildcard plus MIME hints is more compatible with OEM document providers
            // that do not advertise ZIP files consistently (including some Android skins).
            picker.setType("*/*");
            picker.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/zip",
                "application/x-zip-compressed",
                "application/octet-stream"
            });
            picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        } else {
            picker.setType("application/zip");
            picker.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            picker.putExtra(Intent.EXTRA_TITLE, "SOUNDIFY-Music-Backup.zip");
        }

        try {
            startActivityForResult(Intent.createChooser(picker,
                importing ? "Selecionar backup do SOUNDIFY" : "Salvar backup do SOUNDIFY"), requestCode);
        } catch (Exception chooserError) {
            // Some vendor ROMs fail to resolve a chooser even when the document provider exists.
            try {
                startActivityForResult(picker, requestCode);
            } catch (Exception launchError) {
                android.util.Log.e("SOUNDIFY_BACKUP", "Não foi possível abrir o seletor de documentos.",
                    launchError);
                toast("O Android não conseguiu abrir o seletor de arquivos. Verifique se há um app de Documentos ativo.");
                finish();
            }
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_IMPORT && requestCode != REQUEST_EXPORT) {
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            finish();
            return;
        }
        Uri destination = data.getData();
        if (destination == null && data.getClipData() != null
                && data.getClipData().getItemCount() > 0) {
            destination = data.getClipData().getItemAt(0).getUri();
        }
        if (destination == null) {
            toast("Nenhum arquivo foi selecionado.");
            finish();
            return;
        }
        final Uri selectedDocument = destination;
        try {
            int grantFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (grantFlags != 0) getContentResolver().takePersistableUriPermission(selectedDocument, grantFlags);
        } catch (SecurityException ignored) {
            // A provider may grant only a temporary URI permission; the current operation can still proceed.
        } catch (UnsupportedOperationException ignored) { }

        showProgress("import".equals(operation) ? "Verificando e restaurando backup..." : "Criando backup da biblioteca...");
        worker.execute(() -> {
            try {
                if (requestCode == REQUEST_EXPORT) exportBackup(selectedDocument);
                else if (requestCode == REQUEST_IMPORT) restoreBackup(selectedDocument);
                else throw new java.io.IOException("Operação de backup desconhecida.");
                runOnUiThread(() -> {
                    dismissProgress();
                    toast("import".equals(operation)
                        ? "Backup restaurado e verificado. A biblioteca foi atualizada."
                        : "Backup SOUNDIFY criado e verificado.");
                    if ("import".equals(operation)) {
                        Intent changed = new Intent(ACTION_RESTORED);
                        changed.setPackage(getPackageName());
                        sendBroadcast(changed);
                    }
                    finish();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    dismissProgress();
                    toast("Backup não concluído: " + safeMessage(error));
                    finish();
                });
            }
        });
    }

    private void exportBackup(Uri destination) throws Exception {
        SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        JSONObject preferenceSnapshot = new JSONObject();
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            Object value = entry.getValue();
            if (value instanceof String || value instanceof Boolean || value instanceof Integer
                    || value instanceof Long || value instanceof Float) {
                preferenceSnapshot.put(entry.getKey(), value);
            }
        }

        JSONArray descriptors = new JSONArray();
        ArrayList<BackupFile> files = collectFiles(preferences);
        long total = 0L;
        for (int i = 0; i < files.size(); i++) {
            BackupFile file = files.get(i);
            if (file.file.length() > MAX_BACKUP_BYTES - total) {
                throw new java.io.IOException("A biblioteca excede o limite de backup de 10 GB.");
            }
            total += file.file.length();
            file.archivePath = String.format(Locale.ROOT, "files/%05d.bin", i);
            JSONObject item = new JSONObject();
            item.put("old_path", file.file.getCanonicalPath());
            item.put("old_uri", Uri.fromFile(file.file).toString());
            item.put("bucket", file.bucket);
            item.put("name", file.file.getName());
            item.put("entry", file.archivePath);
            item.put("bytes", file.file.length());
            item.put("sha256", LocalMusicVault.sha256(file.file));
            descriptors.put(item);
        }

        JSONObject manifest = new JSONObject();
        manifest.put("format", "SOUNDIFY_MUSIC_BACKUP");
        manifest.put("version", 1);
        manifest.put("created_at", System.currentTimeMillis());
        manifest.put("preferences", preferenceSnapshot);
        manifest.put("files", descriptors);

        try (OutputStream raw = getContentResolver().openOutputStream(destination, "w")) {
            if (raw == null) throw new java.io.IOException("O Android não abriu o destino do backup.");
            try (ZipOutputStream zip = new ZipOutputStream(raw)) {
                zip.putNextEntry(new ZipEntry("manifest.json"));
                zip.write(manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
                byte[] buffer = new byte[64 * 1024];
                for (BackupFile file : files) {
                    zip.putNextEntry(new ZipEntry(file.archivePath));
                    try (InputStream input = new FileInputStream(file.file)) {
                        int read;
                        while ((read = input.read(buffer)) != -1) zip.write(buffer, 0, read);
                    }
                    zip.closeEntry();
                }
                zip.finish();
            }
        }
    }

    private ArrayList<BackupFile> collectFiles(SharedPreferences preferences) throws Exception {
        File library = LocalMusicVault.libraryDirectory(this).getCanonicalFile();
        File trash = LocalMusicVault.trashDirectory(this).getCanonicalFile();
        ArrayList<BackupFile> result = new ArrayList<>();
        collectTree(library, library, "library", result);
        collectTree(trash, trash, "trash", result);

        JSONArray active = new JSONArray(preferences.getString("playlist", "[]"));
        JSONArray deleted = new JSONArray(preferences.getString("trash", "[]"));
        for (int i = 0; i < active.length(); i++) requireReferencedFile(active.optString(i), result);
        for (int i = 0; i < deleted.length(); i++) requireReferencedFile(deleted.optString(i), result);
        return result;
    }

    private void collectTree(File root, File current, String bucket, ArrayList<BackupFile> out) throws Exception {
        if (!current.exists()) return;
        File[] children = current.listFiles();
        if (children == null) throw new java.io.IOException("Não foi possível ler a biblioteca local.");
        for (File child : children) {
            if (child.isDirectory()) collectTree(root, child, bucket, out);
            else if (child.isFile() && !child.getName().endsWith(".part")) {
                String canonical = child.getCanonicalPath();
                if (!canonical.startsWith(root.getCanonicalPath() + File.separator)) {
                    throw new java.io.IOException("Arquivo fora da pasta segura da biblioteca.");
                }
                out.add(new BackupFile(child, bucket));
            }
        }
    }

    private void requireReferencedFile(String uri, ArrayList<BackupFile> files) throws Exception {
        if (uri == null || !uri.startsWith("file:")) {
            throw new java.io.IOException("Existe uma música que não está armazenada na biblioteca local. Reimporte-a antes do backup.");
        }
        String path = Uri.parse(uri).getPath();
        if (path == null) throw new java.io.IOException("Referência de música inválida no índice.");
        File target = new File(path).getCanonicalFile();
        for (BackupFile item : files) if (item.file.getCanonicalFile().equals(target)) return;
        throw new java.io.IOException("Uma música da biblioteca está ausente. Nenhum backup incompleto foi criado.");
    }

    private void restoreBackup(Uri source) throws Exception {
        SharedPreferences existing = getSharedPreferences(PREFS, MODE_PRIVATE);
        JSONArray currentTracks = new JSONArray(existing.getString("playlist", "[]"));
        LocalMusicVault.StorageStats currentStats = LocalMusicVault.getStats(this);
        if (currentTracks.length() > 0 || currentStats.tracks > 0) {
            throw new java.io.IOException("A biblioteca atual não está vazia. Exporte-a primeiro; a restauração foi bloqueada para evitar sobrescrever músicas.");
        }

        HashMap<String, JSONObject> descriptors = new HashMap<>();
        HashMap<String, String> uriMap = new HashMap<>();
        HashMap<String, String> pathMap = new HashMap<>();
        ArrayList<File> createdFiles = new ArrayList<>();
        JSONObject manifest = null;
        long restoredBytes = 0L;
        boolean indexCommitted = false;
        try (InputStream raw = getContentResolver().openInputStream(source);
             ZipInputStream zip = new ZipInputStream(raw)) {
            if (raw == null) throw new java.io.IOException("Não foi possível abrir o arquivo de backup.");
            ZipEntry first = zip.getNextEntry();
            if (first == null || !"manifest.json".equals(first.getName())) {
                throw new java.io.IOException("Backup inválido: manifesto ausente.");
            }
            manifest = new JSONObject(readBounded(zip, 8 * 1024 * 1024));
            if (!"SOUNDIFY_MUSIC_BACKUP".equals(manifest.optString("format"))
                    || manifest.optInt("version", -1) != 1) {
                throw new java.io.IOException("Formato de backup SOUNDIFY incompatível.");
            }
            JSONArray fileList = manifest.optJSONArray("files");
            if (fileList == null) throw new java.io.IOException("Manifesto sem lista de arquivos.");
            for (int i = 0; i < fileList.length(); i++) {
                JSONObject item = fileList.optJSONObject(i);
                if (item == null) throw new java.io.IOException("Manifesto contém um item inválido.");
                String entry = item.optString("entry", "");
                if (!entry.matches("files/[0-9]{5,}\\.bin")) throw new java.io.IOException("Caminho inválido no backup.");
                if (descriptors.put(entry, item) != null) throw new java.io.IOException("Backup contém entradas duplicadas.");
            }

            long declaredTotal = 0L;
            for (JSONObject descriptor : descriptors.values()) {
                long bytes = descriptor.optLong("bytes", -1L);
                if (bytes < 0L || bytes > MAX_BACKUP_BYTES - declaredTotal) {
                    throw new java.io.IOException("O backup declara um tamanho inválido ou superior a 10 GB.");
                }
                declaredTotal += bytes;
            }
            if (getFilesDir().getUsableSpace() < declaredTotal + (32L * 1024L * 1024L)) {
                throw new java.io.IOException("Não há espaço livre suficiente para restaurar este backup com segurança.");
            }

            ZipEntry item;
            while ((item = zip.getNextEntry()) != null) {
                if (item.isDirectory() || "manifest.json".equals(item.getName())) continue;
                JSONObject descriptor = descriptors.get(item.getName());
                if (descriptor == null) throw new java.io.IOException("O backup contém um arquivo não listado no manifesto.");
                long expected = descriptor.optLong("bytes", -1L);
                if (expected < 0L || expected > MAX_BACKUP_BYTES - restoredBytes) {
                    throw new java.io.IOException("O backup ultrapassa o limite de 10 GB.");
                }
                String bucket = descriptor.optString("bucket", "");
                File directory = "trash".equals(bucket)
                    ? LocalMusicVault.trashDirectory(this) : LocalMusicVault.libraryDirectory(this);
                if (!"trash".equals(bucket) && !"library".equals(bucket)) {
                    throw new java.io.IOException("Destino de arquivo inválido no backup.");
                }
                if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException("Não foi possível preparar a biblioteca local.");
                String name = safeFileName(descriptor.optString("name", "audio"));
                File destination = new File(directory, UUID.randomUUID().toString().substring(0, 12) + "_" + name);
                File temporary = new File(directory, "." + UUID.randomUUID() + ".part");
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long copied = 0L;
                try (FileOutputStream output = new FileOutputStream(temporary)) {
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = zip.read(buffer)) != -1) {
                        if (read == 0) continue;
                        copied += read;
                        restoredBytes += read;
                        if (copied > expected || restoredBytes > MAX_BACKUP_BYTES) {
                            throw new java.io.IOException("Tamanho do backup excede o manifesto ou o limite permitido.");
                        }
                        output.write(buffer, 0, read);
                        digest.update(buffer, 0, read);
                    }
                    output.flush();
                    output.getFD().sync();
                } catch (Exception error) {
                    temporary.delete();
                    throw error;
                }
                String actualHash = toHex(digest.digest());
                if (copied != expected || !actualHash.equalsIgnoreCase(descriptor.optString("sha256", ""))) {
                    temporary.delete();
                    throw new java.io.IOException("Falha de integridade SHA-256: " + name);
                }
                if (!temporary.renameTo(destination)) {
                    temporary.delete();
                    throw new java.io.IOException("Não foi possível finalizar a restauração de " + name);
                }
                createdFiles.add(destination);
                String oldPath = descriptor.optString("old_path", "");
                String oldUri = descriptor.optString("old_uri", "");
                String newPath = destination.getCanonicalPath();
                pathMap.put(oldPath, newPath);
                uriMap.put(oldUri, Uri.fromFile(destination).toString());
                zip.closeEntry();
            }

            if (descriptors.size() != createdFiles.size()) {
                throw new java.io.IOException("O backup está incompleto: faltam arquivos.");
            }
            indexCommitted = true;
            restorePreferences(manifest.optJSONObject("preferences"), pathMap, uriMap);
        } catch (Exception error) {
            if (!indexCommitted) {
                for (File file : createdFiles) if (file.exists()) file.delete();
            }
            throw error;
        }
    }

    private void restorePreferences(JSONObject snapshot, HashMap<String, String> pathMap,
            HashMap<String, String> uriMap) throws Exception {
        if (snapshot == null) throw new java.io.IOException("Backup sem dados da biblioteca.");
        ArrayList<String> oldValues = new ArrayList<>();
        oldValues.addAll(pathMap.keySet());
        oldValues.addAll(uriMap.keySet());
        Collections.sort(oldValues, new Comparator<String>() {
            @Override public int compare(String left, String right) {
                return Integer.compare(right.length(), left.length());
            }
        });

        SharedPreferences.Editor editor = getSharedPreferences(PREFS, MODE_PRIVATE).edit().clear();
        Iterator<String> keys = snapshot.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = snapshot.get(key);
            if (value instanceof String) {
                String text = (String) value;
                for (String old : oldValues) {
                    String replacement = pathMap.containsKey(old) ? pathMap.get(old) : uriMap.get(old);
                    if (old != null && !old.isEmpty() && replacement != null) text = text.replace(old, replacement);
                }
                editor.putString(key, text);
            } else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof Number) {
                Number number = (Number) value;
                if (value instanceof Double || value instanceof Float) editor.putFloat(key, number.floatValue());
                else if (number.longValue() >= Integer.MIN_VALUE && number.longValue() <= Integer.MAX_VALUE) {
                    editor.putInt(key, number.intValue());
                } else editor.putLong(key, number.longValue());
            }
        }
        if (!editor.commit()) throw new java.io.IOException("Não foi possível gravar os dados restaurados.");
        try { MusicStateJournal.save(this, getSharedPreferences(PREFS, MODE_PRIVATE)); }
        catch (Exception journalError) {
            android.util.Log.e("SOUNDIFY_BACKUP", "Backup restaurado, mas o diário secundário não foi atualizado.", journalError);
        }
    }

    private String readBounded(ZipInputStream input, int maxBytes) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        int total = 0;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) throw new java.io.IOException("Manifesto de backup muito grande.");
            output.write(buffer, 0, read);
        }
        return output.toString("UTF-8");
    }

    private String safeFileName(String value) {
        String name = value == null ? "audio" : value.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        if (name.trim().isEmpty() || ".".equals(name) || "..".equals(name)) return "audio";
        return name.length() > 140 ? name.substring(name.length() - 140) : name;
    }

    private String toHex(byte[] bytes) {
        StringBuilder value = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) value.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return value.toString();
    }

    private void showProgress(String message) {
        progress = new ProgressDialog(this);
        progress.setMessage(message);
        progress.setCancelable(false);
        progress.show();
    }

    private void dismissProgress() {
        if (progress != null) {
            try { progress.dismiss(); } catch (Exception ignored) { }
            progress = null;
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private String safeMessage(Exception error) {
        return error.getMessage() == null ? "erro inesperado" : error.getMessage();
    }

    @Override protected void onDestroy() {
        dismissProgress();
        worker.shutdown();
        super.onDestroy();
    }

    private static final class BackupFile {
        final File file;
        final String bucket;
        String archivePath;
        BackupFile(File file, String bucket) {
            this.file = file;
            this.bucket = bucket;
        }
    }
}
