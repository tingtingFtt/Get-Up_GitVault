package com.gitvault.app;
import androidx.documentfile.provider.ManagedDocumentListing;
import android.content.Context;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import androidx.documentfile.provider.DocumentFile;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.IOException;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class ManagedDocumentListingTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private DocumentFile directory(){return DocumentFile.fromTreeUri(context,Uri.parse("content://example.documents/tree/root/document/root"));}
    private MatrixCursor cursor(){return new MatrixCursor(new String[]{"document_id","_display_name","mime_type","_size","last_modified"});}
    @Test public void oneCursorSuppliesNamesTypesAndSizesWithoutPerFileProviderLookups()throws Exception{
        try(MatrixCursor cursor=cursor()){
            for(int i=0;i<1000;i++)cursor.addRow(new Object[]{"root/file-"+i,"file-"+i,"application/octet-stream",i,123L});
            DocumentFile[] files=ManagedDocumentListing.read(context,directory(),cursor,()->{});
            assertEquals(1000,files.length);
            for(int i=0;i<files.length;i++){assertEquals("file-"+i,files[i].getName());assertTrue(files[i].isFile());assertFalse(files[i].isDirectory());assertEquals(i,files[i].length());assertEquals(123L,files[i].lastModified());assertEquals("root/file-"+i,DocumentsContract.getDocumentId(files[i].getUri()));}
        }
    }
    @Test public void cancellationDuringMetadataEnumerationStopsImmediately()throws Exception{
        try(MatrixCursor cursor=cursor()){
            for(int i=0;i<20;i++)cursor.addRow(new Object[]{"root/"+i,"file-"+i,"text/plain",1,0});final int[] checks={0};
            try{ManagedDocumentListing.read(context,directory(),cursor,()->{if(++checks[0]==3)throw new IOException("cancelled");});fail("cancellation ignored");}catch(IOException expected){assertEquals("cancelled",expected.getMessage());assertEquals(3,checks[0]);}
        }
    }
    @Test public void duplicateOrIncompleteProviderRowsAreNotTreatedAsAValidEmptyDirectory()throws Exception{
        try(MatrixCursor cursor=cursor()){
            cursor.addRow(new Object[]{"one","same","text/plain",1,0});cursor.addRow(new Object[]{"two","same","text/plain",1,0});
            try{ManagedDocumentListing.read(context,directory(),cursor,()->{});fail("duplicate accepted");}catch(IOException expected){assertTrue(expected.getMessage().contains("重复"));}
        }
        try(MatrixCursor cursor=new MatrixCursor(new String[]{"document_id"})){
            try{ManagedDocumentListing.read(context,directory(),cursor,()->{});fail("missing metadata accepted");}catch(IOException expected){assertTrue(expected.getMessage().contains("缺少"));}
        }
    }
}
