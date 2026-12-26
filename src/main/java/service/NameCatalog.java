package dev.politycraft.service;

import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

public final class NameCatalog {
   private static final Pattern LEGACY_HEX_SUFFIX = Pattern.compile(".*\\s+[0-9a-fA-F]{4}$");
   private static final String[] VILLAGE_NAMES = new String[]{
      "Brinewell",
      "Harrow Cross",
      "Crowford",
      "Saltmarsh",
      "Tallowby",
      "Redmire",
      "Whetstone",
      "Kettleridge",
      "Bramblewick",
      "Larkspur",
      "Blackwater",
      "Spindleton",
      "Grimshaw",
      "Cinderford",
      "Hearthwick",
      "Oxbow",
      "Fallowbrook",
      "Bouldermere",
      "Sootgate",
      "Ashbourne",
      "Peatford",
      "Aldergate",
      "Thistleby",
      "Barrow",
      "Dunwich",
      "Kestrel",
      "Wardenham",
      "Coldstream",
      "Brimstone",
      "Ryegrass",
      "Flintlock",
      "Mireford",
      "Hawthorn",
      "Stroud",
      "Cresswell",
      "Fenwick",
      "Barton",
      "Tarn",
      "Cloverton",
      "Copperwell",
      "Saddleback",
      "Oakhurst",
      "Millford",
      "Ironbridge",
      "Wickham",
      "Mossbank",
      "Nettleford",
      "Rookwood",
      "Barleyfield",
      "Sedgewick",
      "Tallowford",
      "Bramblegate",
      "Stonebridge",
      "Mallow",
      "Alderwick",
      "Foxglove",
      "Birkdale",
      "Chalkwell",
      "Heathfield",
      "Oatridge",
      "Corby",
      "Wrenbury",
      "Shepherd's Fold",
      "Greystone",
      "Willowbend",
      "Thornbury",
      "Ryevale",
      "Hazelbrook",
      "Driftwood",
      "Kilnhouse",
      "Loomwick",
      "Cartwright",
      "Ditchford",
      "Reedham",
      "Sorrel",
      "Broomhill",
      "Clodfield",
      "Staggerford",
      "Pebblebrook",
      "Turnipstone",
      "Crowhurst",
      "Woadmill",
      "Tannery",
      "Maltby",
      "Gorsewick",
      "Cairnton",
      "Bellows",
      "Siltford",
      "Wickerby",
      "Ploughshare",
      "Linden Cross",
      "Hempstead",
      "Yarrow",
      "Rushmere",
      "Slagheap",
      "Quarryman",
      "Beechen",
      "Sparrowhawk",
      "Furlong",
      "Duskwell",
      "Brambleton",
      "Cabbageford",
      "Trestle",
      "Woldgate",
      "Harrowell",
      "Birchford",
      "Paddock",
      "Churnwell",
      "Wortley",
      "Gravelbank",
      "Vetchwood",
      "Coppice",
      "Tallowfield",
      "Sodbury",
      "Brackenhill",
      "Flaxmoor",
      "Oxhaven",
      "Hopsford",
      "Tansy",
      "Lichfield"
   };
   private static final String[] FIRST_NAMES = new String[]{
      "Thomas",
      "Mara",
      "Garrick",
      "Hilda",
      "Owen",
      "Rowan",
      "Nora",
      "Bram",
      "Edith",
      "Alden",
      "Clara",
      "Silas",
      "Tessa",
      "Hugh",
      "Beatrice",
      "Maren",
      "Walter",
      "Agnes",
      "Corbin",
      "Ruth",
      "Martin",
      "Elinor",
      "Gideon",
      "Greta",
      "Arthur",
      "Sybil",
      "Harlan",
      "Mabel",
      "Cedric",
      "Freya",
      "Gilbert",
      "Dora",
      "Alfred",
      "Bess",
      "Bernard",
      "Bridget",
      "Caleb",
      "Cora",
      "Conrad",
      "Delia",
      "Duncan",
      "Elsie",
      "Edmund",
      "Esther",
      "Edwin",
      "Evelyn",
      "Ellis",
      "Flora",
      "Frederick",
      "Frances",
      "Geoffrey",
      "Hannah",
      "Godfrey",
      "Harriet",
      "Graham",
      "Hazel",
      "Harold",
      "Helena",
      "Henry",
      "Ida",
      "Humphrey",
      "Iris",
      "Isaac",
      "Jane",
      "Jasper",
      "Joan",
      "Jonas",
      "Judith",
      "Kenneth",
      "Katherine",
      "Lawrence",
      "Lydia",
      "Leonard",
      "Margaret",
      "Lionel",
      "Martha",
      "Malcolm",
      "Mary",
      "Miles",
      "Matilda",
      "Nathan",
      "Millicent",
      "Nicholas",
      "Miriam",
      "Norman",
      "Nell",
      "Oswald",
      "Olive",
      "Peter",
      "Patience",
      "Philip",
      "Pearl",
      "Ralph",
      "Phoebe",
      "Raymond",
      "Prudence",
      "Reginald",
      "Rebecca",
      "Richard",
      "Rose",
      "Robert",
      "Rosamund",
      "Roger",
      "Sarah",
      "Roland",
      "Susanna",
      "Samuel",
      "Tamsin",
      "Simon",
      "Theodora",
      "Stephen",
      "Ursula",
      "Tobias",
      "Vera",
      "Vincent",
      "Viola",
      "Warren",
      "Winifred",
      "William",
      "Wren"
   };
   private static final String[] LAST_NAMES = new String[]{
      "Reed",
      "Finch",
      "Holt",
      "Cobb",
      "Mercer",
      "Shaw",
      "Hale",
      "Cross",
      "Marsh",
      "Ward",
      "Pike",
      "Moss",
      "Barrow",
      "Miller",
      "Carter",
      "Thorn",
      "Baker",
      "Turner",
      "Cooper",
      "Fletcher",
      "Tanner",
      "Weaver",
      "Mason",
      "Alder",
      "Sutton",
      "Bramwell",
      "Kemp",
      "Hodge",
      "Ashford",
      "Thorpe",
      "Wainwright",
      "Briggs",
      "Abbott",
      "Archer",
      "Atwood",
      "Bailey",
      "Barlow",
      "Barton",
      "Bates",
      "Baxter",
      "Beckett",
      "Bennett",
      "Birch",
      "Bishop",
      "Blackwell",
      "Bowman",
      "Bradford",
      "Brewer",
      "Brooks",
      "Burnett",
      "Butcher",
      "Caldwell",
      "Carpenter",
      "Chambers",
      "Chandler",
      "Chapman",
      "Clarke",
      "Clayton",
      "Clifford",
      "Collier",
      "Compton",
      "Cooke",
      "Croft",
      "Dale",
      "Dawson",
      "Dixon",
      "Dyer",
      "Ellis",
      "Emerson",
      "Farr",
      "Field",
      "Fisher",
      "Ford",
      "Foster",
      "Fowler",
      "Frost",
      "Fuller",
      "Gardner",
      "Garrett",
      "Glover",
      "Goodwin",
      "Graves",
      "Greenwood",
      "Griffin",
      "Harper",
      "Hart",
      "Hawkins",
      "Hayward",
      "Heath",
      "Hill",
      "Holloway",
      "Hooper",
      "Horton",
      "Hudson",
      "Hunt",
      "Ingram",
      "Jennings",
      "Keene",
      "Kerr",
      "Knight",
      "Lambert",
      "Lane",
      "Lawson",
      "Lowe",
      "Manning",
      "Merritt",
      "Nolan",
      "Oakley",
      "Page",
      "Parker",
      "Peck",
      "Perry",
      "Potter",
      "Pratt",
      "Reeves",
      "Sadler",
      "Sawyer",
      "Shepherd",
      "Skinner",
      "Slater",
      "Smith",
      "Spencer",
      "Stanton",
      "Stone",
      "Whitaker",
      "Thatcher",
      "Toller",
      "Walsh"
   };

   private NameCatalog() {
   }

   public static String pickVillageName(int seed, Set<String> takenLower) {
      String base = VILLAGE_NAMES[Math.floorMod(seed, VILLAGE_NAMES.length)];
      if (takenLower != null && takenLower.contains(base.toLowerCase())) {
         for (int i = 0; i < VILLAGE_NAMES.length; i++) {
            String candidate = VILLAGE_NAMES[Math.floorMod(seed + i, VILLAGE_NAMES.length)];
            if (!takenLower.contains(candidate.toLowerCase())) {
               return candidate;
            }
         }

         int suffix = 2;

         while (takenLower.contains((base + " " + suffix).toLowerCase())) {
            suffix++;
         }

         return base + " " + suffix;
      } else {
         return base;
      }
   }

   public static String pickFirstName(UUID seed) {
      long bits = seed == null ? 1L : seed.getMostSignificantBits() ^ seed.getLeastSignificantBits();
      int fIdx = Math.floorMod((int)(bits & 2147483647L), FIRST_NAMES.length);
      return FIRST_NAMES[fIdx];
   }

   public static String pickLastName(UUID seed) {
      long bits = seed == null ? 1L : seed.getMostSignificantBits() ^ seed.getLeastSignificantBits();
      int lIdx = Math.floorMod((int)(bits >>> 17 & 2147483647L), LAST_NAMES.length);
      return LAST_NAMES[lIdx];
   }

   public static String composeName(String first, String last) {
      String f = first != null && !first.isBlank() ? first.trim() : FIRST_NAMES[0];
      String l = last != null && !last.isBlank() ? last.trim() : LAST_NAMES[0];
      return f + " " + l;
   }

   public static String extractLastName(String fullName) {
      if (fullName != null && !fullName.isBlank()) {
         String[] parts = fullName.trim().split("\\s+");
         return parts.length == 0 ? "" : parts[parts.length - 1];
      } else {
         return "";
      }
   }

   public static String replaceLastName(String fullName, String surname) {
      if (surname != null && !surname.isBlank()) {
         String cleanSurname = surname.trim();
         if (fullName != null && !fullName.isBlank()) {
            String[] parts = fullName.trim().split("\\s+");
            if (parts.length == 1) {
               return parts[0] + " " + cleanSurname;
            }

            StringBuilder sb = new StringBuilder();

            for (int i = 0; i < parts.length - 1; i++) {
               if (i > 0) {
                  sb.append(' ');
               }

               sb.append(parts[i]);
            }

            sb.append(' ').append(cleanSurname);
            return sb.toString();
         } else {
            return FIRST_NAMES[0] + " " + cleanSurname;
         }
      } else {
         return fullName == null ? "" : fullName.trim();
      }
   }

   public static String pickLeaderName(String title, UUID seed) {
      String full = composeName(pickFirstName(seed), pickLastName(seed));
      return title != null && !title.isBlank() ? title + " " + full : full;
   }

   public static String pickVillagerName(UUID id) {
      return pickLeaderName(null, id);
   }

   public static boolean isLegacyHexName(String name) {
      if (name == null || name.isBlank()) {
         return true;
      }

      return name.equals("Council") || LEGACY_HEX_SUFFIX.matcher(name.trim()).matches();
   }
}
