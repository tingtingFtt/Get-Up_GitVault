package androidx.documentfile.provider;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.IOException;
import java.util.*;

/** Read child metadata once per directory. Content hashes still read actual bytes.
 * Lives beside DocumentFile because its constructor is package-private; no library class is replaced. */
public final class ManagedDocumentListing {
    public interface Check { void run() throws IOException; }
    private static final String[] COLUMNS={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED};
    public static DocumentFile[] list(Context context,DocumentFile directory,Check check)throws IOException {
        check.run();Uri uri=directory.getUri();
        if(!"content".equals(uri.getScheme())||!DocumentsContract.isTreeUri(uri))return directory.listFiles();
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(uri,DocumentsContract.getDocumentId(uri));
        try(Cursor cursor=context.getContentResolver().query(children,COLUMNS,null,null,null)){
            if(cursor==null)throw new IOException("目录提供者未返回文件清单，未将其当作空目录");
            return read(context,directory,cursor,check);
        }
    }
    public static DocumentFile[] read(Context context,DocumentFile directory,Cursor cursor,Check check)throws IOException {
        int id=cursor.getColumnIndex(COLUMNS[0]),name=cursor.getColumnIndex(COLUMNS[1]),mime=cursor.getColumnIndex(COLUMNS[2]),size=cursor.getColumnIndex(COLUMNS[3]),modified=cursor.getColumnIndex(COLUMNS[4]);
        if(id<0||name<0||mime<0)throw new IOException("目录提供者返回的文件清单缺少名称或类型");
        List<DocumentFile> result=new ArrayList<>();Set<String> names=new HashSet<>(),ids=new HashSet<>();
        while(cursor.moveToNext()){
            check.run();String documentId=cursor.getString(id),displayName=cursor.getString(name),type=cursor.getString(mime);
            if(documentId==null||displayName==null||displayName.isEmpty()||type==null||!names.add(displayName)||!ids.add(documentId))throw new IOException("目录提供者返回重复或无效的文件清单");
            Uri uri=DocumentsContract.buildDocumentUriUsingTree(directory.getUri(),documentId);DocumentFile file=DocumentFile.fromSingleUri(context,uri);
            if(file==null)throw new IOException("无法定位目录文件："+displayName);
            result.add(new Entry(context,directory,file,displayName,type,size>=0&&!cursor.isNull(size)?cursor.getLong(size):0,modified>=0&&!cursor.isNull(modified)?cursor.getLong(modified):0));
        }
        return result.toArray(new DocumentFile[0]);
    }
    private static final class Entry extends DocumentFile {
        private final Context context;private DocumentFile file;private String name,mime;private long size,modified;
        Entry(Context context,DocumentFile parent,DocumentFile file,String name,String mime,long size,long modified){super(parent);this.context=context;this.file=file;this.name=name;this.mime=mime;this.size=size;this.modified=modified;}
        private DocumentFile create(String type,String name){
            try {
                Uri created=DocumentsContract.createDocument(context.getContentResolver(),getUri(),type,name);if(created==null)return null;
                Uri scoped=DocumentsContract.buildDocumentUriUsingTree(getUri(),DocumentsContract.getDocumentId(created));
                try(Cursor cursor=context.getContentResolver().query(scoped,COLUMNS,null,null,null)){
                    if(cursor==null)throw new IOException("无法读取新建目录项");
                    DocumentFile[] rows=read(context,this,cursor,()->{});if(rows.length!=1)throw new IOException("新建目录项信息无效");return rows[0];
                }
            } catch(IOException error){throw new java.io.UncheckedIOException(error);}
        }
        @Override public DocumentFile createFile(String mime,String name){return create(mime,name);}
        @Override public DocumentFile createDirectory(String name){return create(DocumentsContract.Document.MIME_TYPE_DIR,name);}
        @Override public Uri getUri(){return file.getUri();}
        @Override public String getName(){return name;}
        @Override public String getType(){return isDirectory()?null:mime;}
        @Override public boolean isDirectory(){return DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);}
        @Override public boolean isFile(){return !isDirectory()&&!mime.isEmpty();}
        @Override public boolean isVirtual(){return file.isVirtual();}
        @Override public long lastModified(){return modified;}
        @Override public long length(){return size;}
        @Override public boolean canRead(){return file.canRead();}
        @Override public boolean canWrite(){return file.canWrite();}
        @Override public boolean delete(){return file.delete();}
        @Override public boolean exists(){return file.exists();}
        @Override public DocumentFile[] listFiles(){try{return list(context,this,()->{});}catch(IOException error){throw new java.io.UncheckedIOException(error);}}
        @Override public boolean renameTo(String value){
            try {
                Uri renamed=DocumentsContract.renameDocument(context.getContentResolver(),getUri(),value);if(renamed==null)return false;
                Uri scoped=DocumentsContract.buildDocumentUriUsingTree(getUri(),DocumentsContract.getDocumentId(renamed));
                DocumentFile updated=DocumentFile.fromSingleUri(context,scoped);if(updated==null)return false;file=updated;
                try(Cursor cursor=context.getContentResolver().query(scoped,COLUMNS,null,null,null)){
                    if(cursor==null)return false;DocumentFile[] rows=read(context,getParentFile(),cursor,()->{});if(rows.length!=1)return false;
                    Entry entry=(Entry)rows[0];name=entry.name;mime=entry.mime;size=entry.size;modified=entry.modified;return true;
                }
            }catch(Exception error){return false;}
        }
    }
}
