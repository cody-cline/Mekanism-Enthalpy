import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import javax.imageio.ImageIO;

/** Standalone 16px sprite source for the 0.2 industrial set. Run from the repository root with Java 21. */
class IndustrialSprites {
    static final Path ROOT = Path.of("src/main/resources/assets/mekenthalpy/textures");

    static void paint(BufferedImage image, String[] rows, String palette, int x, int y) {
        String[] colors = palette.split(" ");
        for (int i=0; i<rows.length; i++) {
            for (int j=0; j<rows[i].length(); j++) {
                char ch = rows[i].charAt(j);
                if (ch != '.') image.setRGB(x+j, y+i, 0xff000000 | Integer.parseInt(colors[ch-'A'],16));
            }
        }
    }
    static BufferedImage sprite(String[] rows, String palette) {
        var image = new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        paint(image,rows,palette,0,0);
        return image;
    }
    static void write(String id, BufferedImage image) throws Exception {
        Path path = ROOT.resolve(id+".png");
        Files.createDirectories(path.getParent());
        ImageIO.write(image,"png",path.toFile());
    }
    static void part(String name, String colors, String pattern) throws Exception {
        var image = ImageIO.read(ROOT.resolve("item/fluid_capacity_augment.png").toFile());
        for (int y = 5; y <= 11; y++) {
            for (int x = 4; x <= 12; x++) {
                image.setRGB(x, y, x == 4 || x == 12 || y == 5 || y == 11 ? 0xff323b40 : 0xff20282d);
            }
        }
        String[] lines = pattern.split("/");
        if (lines.length!=7) throw new IllegalArgumentException(name);
        for(String line : lines) if (line.length()!=8) throw new IllegalArgumentException(name+" "+line);
        paint(image,lines,colors,4,5);
        write("item/"+name,image);
    }
    static void icon(String name, String colors, int x, int y, String... rows) throws Exception {
        var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        paint(image, rows, colors, x, y);
        write("item/" + name, image);
    }

    static void capsuleMarks() throws Exception {
        String glass = "21323b 47717a 93b1ac e1ece0 ";
        // Small emblems sit inside the upper glass. The rim, grip and brass
        // clasp of the reusable capsule are still visible on every filled item.
        for (var pair : Map.of(
              "chicken", "....E.../..CDDE../.CDDDFFC/..CDFE../...CC...",
              "cow", ".D....D./.CEFFEC./..FEEFCC/..ECCEC./...FF...",
              "pig", "EE....EE/.FFFFF../.FCDCF../..EDDE../..FEFE..",
              "sheep", "..DDDD../.DCDDCD./.DDDDFD./..EFFEE./...EE...",
              "creeper", "...FFFF./..FEEF../..FFFF../...EE.../..EFEF..",
              "zombie", "..EEEE../..FEEF../..FFEEC./..EFFFC./...CCC..",
              "spider", ".C....C./C.CEEC.C/.CEFFEC./.CEEEEC./C.C..C.C",
              "blaze", "..F..F../.E.FF.E./.ECCEE../..EFF.E./.E..E...",
              "slime", "......../..FFFF../.FCFFCF./.FFFFEF./..EEEE..",
              "magma_cube", "..EEEE../.FFFFFF./..EEEE../.FCDDCF./..EEEE..").entrySet()) {
            String pigment = switch (pair.getKey()) {
                case "chicken", "blaze" -> "b6611c ffcd66";
                case "cow" -> "664436 a47c5e";
                case "pig" -> "a85d62 f7a7a2";
                case "sheep" -> "6d7576 c7cec5";
                case "creeper", "slime" -> "3d714d 94c875";
                case "zombie" -> "467568 77a483";
                case "spider" -> "4d3b4b c9574d";
                default -> "7f322c f38b35";
            };
            var mark = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            paint(mark, pair.getValue().split("/"), glass + pigment, 4, 2);
            paint(mark, new String[]{"ABBC","BBBB","ABB."}, "40696b 5e9891 9ac7b8", 6, 10);
            write("item/capsule_mark/" + pair.getKey(), mark);
        }
    }

    public static void main(String[] args) throws Exception {
        String bronze = "884530 d67c3d ffce78 ffe5a2 637577 afbcb9";
        String cool = "285563 3b91a3 74dbe2 a6f2eb 657376 bccbc6";
        String green = "35594a 599569 9bcb7d d1e59a 657376 bccbc6";
        capsuleMarks();
        part("reconstruction_augment",bronze,".FF..FF./.FE..EE./..FFFF../...FE.../..FE..../.FE..CD./FE...DC.");
        part("wireless_charging_augment",cool,"..FFFF../.F....F./..CCCC../.C....C./...CC.../...FF.../..EEEE..");
        part("creature_processing_augment",green,"..FFFF../.EC..CE./.E.BB.E./..CFFC../..BFFB../.E.CC.E./..EEEE..");
        write("item/capture_capsule",sprite(new String[]{
            "................","......AAAA......","....AABBCCAA....","...ABDEEEECCA...",
            "..ABDEEFFEECCA..","..ABDEFGGFECCA..",".AABBBFGGFCCCAA.",".AHHHHIIJJKKKKA.",
            ".AKKKKJIIJKKKKA.",".AACCCFGGFCBBAA.","..ACCCFGGFCBBA..","..ACCDFEEFCBBA..",
            "...ACCDDECCBA...","....AACCCCAA....","......AAAA......","................"},
            "20282d 52636a 819899 b0cdcc d9f2e9 47838a 72c4be b16739 eca547 ffd88e 81452d"));
    }
}
