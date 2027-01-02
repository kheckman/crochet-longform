package com.kheckman.crochetlongform.core;

import com.kheckman.crochetlongform.core.Entry.Kind;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The abbreviations and ordinary words the app knows without being told. */
final class BuiltIn {
    /** Plain stitches, shortest first. Used to work out what "inc" and "dec" are made of. */
    static final Map<Terms, List<String>> BASIC = new HashMap<>();
    private static final Map<Terms, Map<String, Entry>> TABLES = new HashMap<>();
    private static final Set<String> ENGLISH = new HashSet<>(Arrays.asList((
            "too curl a i an as at be by do go he if in is it me my no of on or so to up us we you all and any are bag big but can "
            + "aka bind crab fig hard hint cut day did don't ear end eye far few for get got had has her him his how its leg let lay log lot low "
            + "made make may men mix more most much must nose not now odd off old one only onto open opt our out over own "
            + "pair part pin pink plan pom put rim rib ring row rows run same see set sew she show side sit six size "
            + "slip snug sock soft some stem step stop such tail take ten than that the them then they thin this tie tied top "
            + "toy trim try turn two use used via was way wear were what when wide will wing wire with wool work wrap "
            + "yarn yes yet your yard yards zero able also arm arms away back bead beak belt body both bow brim call came "
            + "care cast chin clip cone cord cuff dark does done down draw each ears edge ends even ever eyes face fall "
            + "feet felt fill find fine firm five flat flip fold foot form four free from full fur give glue goes gold "
            + "good gray grey grip hair half hand hang hat have head heel help here hide hold hole hook hoop horn into "
            + "join just keep knit knot know last lace leaf left legs lie like line lion long look loop loops main many mark "
            + "mind move neck need new next note nine oval pass past paws paw per pick pull push rest right roll rope "
            + "seam sewn sides skip sky slit stay stuff swap tab tabs tag tan than there three tight till tip tips told tuft "
            + "tube turns twice until very wait want warp wash well while wood worn yarns yoke black white red blue "
            + "green brown cream color colour mm cm in inch gram grams oz g m yd yds once eight seven top base bear bee "
            + "bird bug cat cow dog duck fish fox frog owl pig cup ball bell star moon sun tree bud hem lap mesh spot "
            + "hour min mins sec hers ours says said free pdf photo page part vs etc eg ie ok note tbd usa uk faux "
            + "miss ea every first second third evenly around across together between before after same made total "
            + "gap gaps pop zip add adds left lift near neat nice meet dk aran "
            + "come comes came goes gone give gives given takes taken took want needs look looks like love feel felt easy hard nice soft thick thin "
            + "cute fun much very well says tell told show shows shown ready happy enjoy began begun went held kept tied ties tie knot knots tighter none plus pose pull sure sits snap spin such tack tall team "
            + "age ago aim air area ask baby bad band bath bed been bend bent best bit book box boy bulk bump busy buy "
            + "card case cold cool cosy cozy damp deal deep door drop dry dye ease east else fact fast fit gift girl "
            + "grow high home hope huge idea iron item jump kind knee lack late lead lean less life list live lose lost "
            + "mean mid mine moss name nor pale palm path rich rise room rub rule safe sag sage save say seat seen self "
            + "send shy sign silk skin slow soak sole soon sort suit talk tape task tidy tool torn tuck tug ugly undo "
            + "upon vary view walk wall warm wave week west wet who why wind word wore "
            + "test text thus time tiny toe toes true type unit wavy weft wish won't can't it's you'll you're i'm that's")
            .split(" ")));

    static {
        BASIC.put(Terms.US, Arrays.asList("sc", "hdc", "dc", "tr"));
        BASIC.put(Terms.UK, Arrays.asList("dc", "htr", "tr", "dtr"));
        TABLES.put(Terms.US, table(new String[][] {
                {"sc", "single crochet"}, {"hdc", "half double crochet"}, {"dc", "double crochet"},
                {"tr", "treble crochet"}, {"trc", "treble crochet"}, {"tc", "treble crochet"}, {"dtr", "double treble crochet"}}));
        TABLES.put(Terms.UK, table(new String[][] {
                {"dc", "double crochet"}, {"htr", "half treble crochet"}, {"tr", "treble crochet"},
                {"dtr", "double treble crochet"}, {"ttr", "triple treble crochet"}}));
    }

    private BuiltIn() {
    }

    static Entry get(Terms terms, String key) {
        return TABLES.get(terms).get(key);
    }

    static Map<String, Entry> all(Terms terms) {
        return Collections.unmodifiableMap(TABLES.get(terms));
    }

    static boolean isEnglish(String word) {
        String w = word.toLowerCase();
        if (w.startsWith("magic ") || ENGLISH.contains(w) || w.endsWith("s") && ENGLISH.contains(w.substring(0, w.length() - 1))) {
            return true;
        }
        if (w.contains("-")) {
            for (String part : w.split("-")) {
                if (!part.matches("\\d*") && !isEnglish(part)) {
                    return false;
                }
            }
            return true;
        }
        // Longer words with a vowel are taken as English. Abbreviations are short or have none.
        return w.length() >= 5 && w.matches("[a-z']+") && w.matches(".*[aeiouy].*");
    }

    private static Map<String, Entry> table(String[][] stitches) {
        Map<String, Entry> t = new LinkedHashMap<>();
        for (String[] s : stitches) {
            put(t, Kind.STITCH, s[0], s[1]);
            put(t, Kind.POST, "fp" + s[0], "front post " + s[1]);
            put(t, Kind.POST, "bp" + s[0], "back post " + s[1]);
            put(t, Kind.STITCH, "ext " + s[0], "extended " + s[1]);
        }
        put(t, Kind.STITCH, "sl st", "slip stitch");
        put(t, Kind.STITCH, "hdc sl st", "half double crochet slip stitch");
        put(t, Kind.STITCH, "slst", "slip stitch");
        put(t, Kind.STITCH, "ss", "slip stitch");
        put(t, Kind.CHAIN, "ch", "chain");
        put(t, Kind.SKIP, "sk", "skip");
        put(t, Kind.SKIP, "miss", "skip");
        put(t, Kind.SKIP, "skip", "skip");
        put(t, Kind.PHRASE, "inv dec", "invisible decrease over the next 2 stitches");
        put(t, Kind.LOOP, "blo", "back loop only");
        put(t, Kind.LOOP, "flo", "front loop only");
        put(t, Kind.NOUN, "shell", "shell");
        put(t, Kind.NOUN, "fsc", "foundation single crochet");
        put(t, Kind.NOUN, "fhdc", "foundation half double crochet");
        put(t, Kind.NOUN, "sh", "shell");
        put(t, Kind.NOUN, "cluster", "cluster");
        put(t, Kind.NOUN, "cl", "cluster");
        put(t, Kind.NOUN, "puff", "puff stitch");
        put(t, Kind.NOUN, "popcorn", "popcorn stitch");
        put(t, Kind.NOUN, "pc", "popcorn stitch");
        put(t, Kind.NOUN, "bobble", "bobble stitch");
        put(t, Kind.NOUN, "bo", "bobble stitch");
        put(t, Kind.NOUN, "picot", "picot");
        put(t, Kind.NOUN, "v-st", "V-stitch");
        String[][] plain = {
                {"st", "stitch"}, {"sts", "stitches"}, {"chs", "chains"}, {"sp", "space"}, {"sps", "spaces"},
                {"ch-sp", "chain space"}, {"ch-sps", "chain spaces"}, {"lp", "loop"}, {"lps", "loops"},
                {"bl", "back loop"}, {"fl", "front loop"}, {"mr", "magic ring"},
                {"rnd", "round"}, {"rnds", "rounds"}, {"rep", "repeat"}, {"reps", "repeats"}, {"rem", "remaining"},
                {"beg", "beginning"}, {"prev", "previous"}, {"foll", "following"}, {"cont", "continue"},
                {"alt", "alternate"}, {"approx", "approximately"}, {"bet", "between"}, {"btw", "between"},
                {"tog", "together"}, {"yo", "yarn over"}, {"yoh", "yarn over hook"}, {"yrh", "yarn round hook"},
                {"rs", "right side"}, {"ws", "wrong side"}, {"tch", "turning chain"}, {"t-ch", "turning chain"},
                {"fo", "fasten off"}, {"cc", "contrasting color"}, {"pm", "place marker"},
                {"sm", "stitch marker"}, {"hk", "hook"}, {"ea", "each"}, {"col", "color"}, {"pat", "pattern"},
                {"patt", "pattern"}, {"rsf", "right side facing"}, {"wsf", "wrong side facing"}, {"oc", "original chain"}};
        for (String[] p : plain) {
            put(t, Kind.PLAIN, p[0], p[1]);
        }
        return t;
    }

    private static void put(Map<String, Entry> table, Kind kind, String key, String text) {
        table.put(key, new Entry(key, text, kind, Entry.Source.BUILT_IN));
    }
}
