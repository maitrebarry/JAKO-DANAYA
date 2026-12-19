package com.smboutique.api.util;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/** Logo envoyé par une boutique : vérifié, puis réduit pour ne pas alourdir chaque facture. */
public record LogoImage(byte[] contenu, String extension) {

    private static final int COTE_MAX = 1200;

    /** @return null si le fichier n'est pas une image PNG ou JPEG lisible. */
    public static LogoImage lire(byte[] fichier) {
        try (ImageInputStream entree = ImageIO.createImageInputStream(new ByteArrayInputStream(fichier))) {
            Iterator<ImageReader> lecteurs = ImageIO.getImageReaders(entree);
            if (!lecteurs.hasNext()) return null;
            ImageReader lecteur = lecteurs.next();
            try {
                boolean png = "png".equalsIgnoreCase(lecteur.getFormatName());
                if (!png && !"jpeg".equalsIgnoreCase(lecteur.getFormatName())) return null;
                lecteur.setInput(entree);
                int cote = Math.max(lecteur.getWidth(0), lecteur.getHeight(0));
                String extension = png ? "png" : "jpg";
                ImageReadParam param = lecteur.getDefaultReadParam();
                // Une grande photo n'est pas chargée en entier en mémoire.
                int pas = Math.max(1, cote / (2 * COTE_MAX));
                param.setSourceSubsampling(pas, pas, 0, 0);
                BufferedImage image = lecteur.read(0, param);
                return cote <= COTE_MAX ? new LogoImage(fichier, extension) : new LogoImage(reduire(image, png, extension), extension);
            } finally {
                lecteur.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public String dataUri() {
        return "data:image/" + ("png".equals(extension) ? "png" : "jpeg") + ";base64,"
                + java.util.Base64.getEncoder().encodeToString(contenu);
    }

    private static byte[] reduire(BufferedImage image, boolean transparence, String extension) throws IOException {
        double echelle = Math.min(1, (double) COTE_MAX / Math.max(image.getWidth(), image.getHeight()));
        int l = Math.max(1, (int) Math.round(image.getWidth() * echelle));
        int h = Math.max(1, (int) Math.round(image.getHeight() * echelle));
        BufferedImage petite = new BufferedImage(l, h, transparence ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = petite.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image, 0, 0, l, h, null);
        g.dispose();
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ImageIO.write(petite, extension, sortie);
        return sortie.toByteArray();
    }
}
