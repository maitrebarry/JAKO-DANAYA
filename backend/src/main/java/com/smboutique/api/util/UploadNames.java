package com.smboutique.api.util;

import java.util.UUID;

public final class UploadNames {

    private UploadNames() {}

    /** Nom de fichier unique, sans chemin ni caractère spécial venant du client. */
    public static String unique(String originalFilename) {
        String name = originalFilename == null ? "" : originalFilename;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("\\.{2,}", ".");
        if (name.length() > 100) name = name.substring(name.length() - 100);
        return UUID.randomUUID() + "_" + (name.isBlank() ? "fichier" : name);
    }
}
