package app.keyscope.rhythm;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.UUID;

/** Read-only, single-file grant to the system installer. No external paths. */
public final class UpdateProvider extends ContentProvider {
    static final String TOKEN="installerToken";
    private static final String TYPE="application/vnd.android.package-archive";
    static Intent installer(Context c){
        String token=UUID.randomUUID().toString();
        c.getSharedPreferences("exports",0).edit().putString(TOKEN,token).apply();
        Uri uri=Uri.parse("content://"+SettingsReceiver.APP+".installer/"+token+"/MalodyV.apk");
        return new Intent(Intent.ACTION_VIEW).setDataAndType(uri,TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
    private File apk(Uri uri){
        Context c=getContext();
        String token=c.getSharedPreferences("exports",0).getString(TOKEN,"");
        if(token.isEmpty()||!("/"+token+"/MalodyV.apk").equals(uri.getPath()))throw new SecurityException();
        return new File(c.getCacheDir(),"local-builder/signed.apk");
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri uri){apk(uri);return TYPE;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(apk(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] columns,String where,String[] args,String order){
        File f=apk(uri);
        if(columns==null)columns=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor cursor=new MatrixCursor(columns);
        MatrixCursor.RowBuilder row=cursor.newRow();
        for(String key:columns){
            if(OpenableColumns.DISPLAY_NAME.equals(key))row.add("MalodyV.apk");
            else if(OpenableColumns.SIZE.equals(key))row.add(f.length());
            else row.add(null);
        }
        return cursor;
    }
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String w,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String w,String[] a){throw new UnsupportedOperationException();}
}
