package me.mehadi.hyperosnotificationfix;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Adds or removes extra packages over ADB, then opens the status screen:
 *   adb shell am start -n me.mehadi.hyperosnotificationfix/.ManageActivity --es add com.google.android.gm
 *   adb shell am start -n me.mehadi.hyperosnotificationfix/.ManageActivity --es remove com.google.android.gm
 *
 * The manifest requires android.permission.DUMP to start this. The ADB shell holds
 * it and normal apps can't get it, so other apps can't change the protected list.
 */
public class ManageActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String add = getIntent().getStringExtra("add");
        String remove = getIntent().getStringExtra("remove");
        if (add != null) {
            Guard.add(this, Guard.parse(add));
        }
        if (remove != null) {
            String result = Guard.remove(this, Guard.parse(remove));
            Toast.makeText(this, result, Toast.LENGTH_LONG).show();
        }
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }
}
