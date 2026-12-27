package org.openweb.browser;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

// Receives links from other apps and hands them to the one browser window.
public class LinkActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String url = getIntent().getDataString();
        if (url != null && url.matches("(?i)https?://.*"))
            startActivity(new Intent(this, MainActivity.class).setData(getIntent().getData())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
