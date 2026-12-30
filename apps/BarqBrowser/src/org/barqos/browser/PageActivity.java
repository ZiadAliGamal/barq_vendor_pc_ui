package org.barqos.browser;

import android.app.Activity;
import android.app.SearchManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** Hands a page over to the App center, and is gone before anybody sees it. */
public final class PageActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Uri page = Intent.ACTION_WEB_SEARCH.equals(getIntent().getAction()) ? search(getIntent().getStringExtra(SearchManager.QUERY)) : getIntent().getData();
        Intent open = new Intent().setClassName("org.barqos.apps", "org.barqos.apps.BrowserActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(open.setData(isPage(page) ? page : null));
        finish();
    }

    private static boolean isPage(Uri page) {
        return page != null && ("http".equalsIgnoreCase(page.getScheme()) || "https".equalsIgnoreCase(page.getScheme()));
    }

    /** What somebody looks for: words, or an address. */
    private static Uri search(String words) {
        if (words == null || words.isBlank()) return null;
        Uri page = Uri.parse(words.trim());
        return isPage(page) ? page : Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q", words).build();
    }
}
