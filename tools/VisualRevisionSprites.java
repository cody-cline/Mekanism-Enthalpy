import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Original 16px sprites for the revised industrial models. Run from the project root. */
class VisualRevisionSprites {
    static final Path ROOT = Path.of("src/main/resources/assets/mekenthalpy/textures");
    static BufferedImage blank() { return new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB); }
    static void box(BufferedImage img,int x,int y,int w,int h,int c) {
        for(int j=y;j<y+h;j++)for(int i=x;i<x+w;i++) if(i>=0&&i<16&&j>=0&&j<16)img.setRGB(i,j,0xff000000|c);
    }
    static void save(String key,BufferedImage img)throws Exception {
        Path p=ROOT.resolve(key+".png");Files.createDirectories(p.getParent());ImageIO.write(img,"png",p.toFile());
    }
    // This is the existing project's six-tone machine housing palette. Accents use
    // the same off/on colors as its transposer, press and brewer.
    static int machineColor(char key, boolean active) {
        return switch (key) {
            case 'a' -> 0x373e42;
            case 'b' -> 0x495156;
            case 'c' -> 0x292d31;
            case 'd' -> 0x798587;
            case 'e' -> 0x96a1a0;
            case 'f' -> 0x5d6669;
            case 'g' -> 0x171b20;
            case 'h' -> 0xb5bfba;
            case 'u' -> 0x3e2b27;
            case 'v' -> active ? 0xa96432 : 0x74422b;
            case 'k' -> active ? 0xd59548 : 0x8d5834;
            case 'i' -> 0xb6ebe0;
            case 'o' -> 0xf78125;
            case 'x' -> 0xffc74c;
            case 't' -> 0x213b46;
            case 'w' -> active ? 0x5398a6 : 0x346475;
            case 'y' -> active ? 0x80c8c7 : 0x5398a6;
            case 'l' -> 0x31453a;
            case 'm' -> active ? 0x79a368 : 0x4d714e;
            case 'n' -> active ? 0xafd38a : 0x79a368;
            case 'q' -> 0x262238;
            case 'p' -> active ? 0x815484 : 0x50405e;
            case 'z' -> active ? 0xad7db1 : 0x50405e;
            case 'r' -> active ? 0x8d2730 : 0x641d28;
            case 's' -> active ? 0xb73839 : 0x8d2730;
            default -> throw new IllegalArgumentException("Unknown machine color " + key);
        };
    }

    static void panel(BufferedImage image, String pattern, int x, int y, int width, boolean active) {
        String[] rows = pattern.split("/");
        for (int row = 0; row < rows.length; row++) {
            if (rows[row].length() != width) throw new IllegalArgumentException(rows[row]);
            for (int col = 0; col < width; col++) {
                box(image, x + col, y + row, 1, 1, machineColor(rows[row].charAt(col), active));
            }
        }
    }

    static BufferedImage existingFront(String name) throws Exception {
        // ImageIO loads a fresh copy: keep the approved outer frame and its
        // asymmetric highlights exactly, and only replace the functional inset.
        return ImageIO.read(ROOT.resolve("block/machine/" + name + ".png").toFile());
    }

    static void machine(String id, boolean active) throws Exception {
        var img = existingFront("pulverizer");
        String inset = switch (id) {
            // The guides, ram and contact pad describe where the tool meets the block.
            case "autonomous_activator" ->
                  "bfddedddddfb/bcccdffdcccb/fcdgduudgdcf/dfggdvvdfgfd"
                  + "/ehfgduudgfhe/vvvhdeedhvvv/uccghddhggcu/bccgdeedggcb"
                  + "/bffcdffdcffb/fbbvbbccmbbf";
            // The teeth point into an open bore; the lower slot is the drop chute.
            case "terrain_breaker" ->
                  "bffddedddffb/bfcdhvvhdcfb/ccdhdggdhdcc/cvhggddggdvc"
                  + "/cudgfhhfgduc/cvdgfhhfgdvc/cudggddggduc/bccdhedhddcb"
                  + "/bbfccgcccfbb/fbrggggggvbf";
            // A split gate around a capsule chamber and the separate dispensing slot.
            case "creature_encapsulator" ->
                  "bbfdddhddfbb/bfvdwwwwdvfb/fcdwtyllwdcf/fcgtymmmtgcf"
                  + "/dvvggddggvvd/dkkedeedekkd/fcgtmnmmtgcf/fcdwttttwdcf"
                  + "/bfdddwwdddfb/bbmcggggcrbb";
            case "arcane_ensorcellator" ->
                  "bbfddddddfbb/bcqdddeddqcb/fcqwpzzpwtcf/fcgwqzzqwgcf"
                  + "/fcgqqppqqgcf/bcdggvvggdcb/bcdefvvfedcb/bcddeddefdcb"
                  + "/bfccccccccfb/fbtggggggvbf";
            // Three metering jets above the die, liquid sight glass and a bottom discharge.
            case "fluid_fabricator" ->
                  "bddddeeddddb/bcvdvvdvcdwb/fcdgdgdgcdyb/fcggggggcdwb"
                  + "/bcddedddcdwb/bcfcfcfccdtb/bcdededdcdwb/bfcddddfcdfb"
                  + "/bffcccccccbb/fbvggggggtbf";
            default -> throw new IllegalArgumentException(id);
        };
        panel(img, inset, 2, 3, 12, active);
        if (active) {
            // Only the working part moves or lights. Reuse the state's normal model
            // and its exact item/side orientation.
            switch (id) {
                case "autonomous_activator" -> panel(img, "vhheehhv/ggdhhdgg", 4, 8, 8, true);
                case "terrain_breaker" -> panel(img, "gheddh/dhgged/edgghd/gheddh", 5, 6, 6, true);
                case "creature_encapsulator" -> panel(img, "yny/min", 6, 6, 3, true);
                case "arcane_ensorcellator" -> panel(img, "pzzp/qzzq/qpzq", 6, 6, 4, true);
                case "fluid_fabricator" -> panel(img, "wgwgw/ygygy", 5, 6, 5, true);
            }
        }
        save("block/machine/" + id + (active ? "_active" : ""), img);
    }

    public static void main(String[] args)throws Exception {
        for(String id:new String[]{"autonomous_activator","terrain_breaker","creature_encapsulator","arcane_ensorcellator",
                "fluid_fabricator"})
            for(boolean active:new boolean[]{false,true})machine(id,active);
    }
}
