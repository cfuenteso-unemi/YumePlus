/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

/** r72 item 46: stands in for an installed video player; records what it was handed and closes. */
public class StubLiveActivity extends Activity {
    public static volatile String lastUri = null;
    public static final String ACTION_GOT = "dev.asfakul.yumeiro.test.R72_STUB_GOT";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent i = getIntent();
        lastUri = i.getData() == null ? "" : i.getData().toString();
        Log.i("R72LIVE", "STUB got " + lastUri + " type=" + i.getType());
        // r73: this activity runs in the test package's own process, not the instrumented app's, so the static field
        // never reached the test (run 51545472622). It tells the test by a broadcast the test registers for.
        sendBroadcast(new Intent(ACTION_GOT).putExtra("uri", lastUri));
        setResult(RESULT_CANCELED);
        finish();
    }
}
