package com.kheckman.crochetlongform.core;

import java.net.URI;
import java.util.Locale;

/** Sites whose pages never hold the written pattern, so their links lead to instructions instead. */
public enum ImportSite {
    RAVELRY("ravelry.com"), ETSY("etsy.com"), RIBBLR("ribblr.com");

    private final String host;

    ImportSite(String host) {
        this.host = host;
    }

    /** The site the address belongs to, or null if the page is worth reading. */
    public static ImportSite of(String address) {
        String host;
        String path;
        try {
            URI uri = URI.create(address.trim());
            host = uri.getHost();
            path = uri.getPath();
        } catch (IllegalArgumentException e) {
            return null;
        }
        // A file is read like any other.
        if (host == null || path != null && path.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return null;
        }
        host = host.toLowerCase(Locale.ROOT);
        for (ImportSite site : values()) {
            if (host.equals(site.host) || host.endsWith("." + site.host)) {
                return site;
            }
        }
        return null;
    }
}
