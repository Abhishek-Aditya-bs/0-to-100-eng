/*
Problem 62: Design a Food Rating System  [Arrays & Hashing | Medium]
LeetCode: 2353 - https://leetcode.com/problems/design-a-food-rating-system/

--- PROBLEM STATEMENT ---
Design a food rating system. Implement the FoodRatings class:
  FoodRatings(String[] foods, String[] cuisines, int[] ratings)
      Initializes the system; foods[i] has cuisine cuisines[i] and initial rating ratings[i].
  void changeRating(String food, int newRating)
      Changes the rating of the named food.
  String highestRated(String cuisine)
      Returns the name of the highest-rated food for that cuisine; on a tie return the
      lexicographically smaller name.
Constraints: 1 <= n <= 2*10^4; all food names distinct; up to 2*10^4 total calls to
changeRating + highestRated.

Worked example:
    foods=["kimchi","miso","sushi","moussaka","ramen","bulgogi"],
    cuisines=["korean","japanese","japanese","greek","japanese","korean"],
    ratings=[9,12,8,15,14,7]
    highestRated("korean")   -> "kimchi"
    highestRated("japanese") -> "ramen"
    changeRating("sushi",16); highestRated("japanese") -> "sushi"
    changeRating("ramen",16); highestRated("japanese") -> "ramen"  (tie 16 vs 16, "ramen" < "sushi")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Store each food's cuisine and rating in hash maps. For highestRated, scan every food, keep the
ones matching the cuisine, and pick the max rating breaking ties lexicographically. changeRating
is O(1) but highestRated is O(n) per query, giving O(q*n) overall which is too slow when both
queries and foods are large.

--- OPTIMAL (how I'd explain it in an interview) ---
Per cuisine, maintain a TreeSet of (rating, foodName) ordered by rating DESCENDING then name
ASCENDING, so the first element is exactly the answer. Keep maps food->cuisine and food->rating.
On changeRating, remove the old (rating, food) entry from that cuisine's set, update the rating
map, and reinsert the new entry. highestRated is just set.first(). Both ops are O(log n).
*/

import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;

class DesignAFoodRatingSystem {

    private final Map<String, String> foodToCuisine = new HashMap<>();
    private final Map<String, Integer> foodToRating = new HashMap<>();

    // Holds one (rating, food) record so the TreeSet can order by rating desc then name asc.
    private static class Entry {
        int rating;
        String food;
        Entry(int rating, String food) { this.rating = rating; this.food = food; }
    }

    private final Map<String, TreeSet<Entry>> sets = new HashMap<>();

    public DesignAFoodRatingSystem(String[] foods, String[] cuisines, int[] ratings) {
        for (int i = 0; i < foods.length; i++) {
            String food = foods[i], cuisine = cuisines[i];
            int rating = ratings[i];
            foodToCuisine.put(food, cuisine);
            foodToRating.put(food, rating);
            // higher rating first; for equal ratings, lexicographically smaller name first
            sets.computeIfAbsent(cuisine, c -> new TreeSet<>(
                    (a, b) -> a.rating != b.rating ? b.rating - a.rating : a.food.compareTo(b.food)));
            sets.get(cuisine).add(new Entry(rating, food));
        }
    }

    public void changeRating(String food, int newRating) {
        String cuisine = foodToCuisine.get(food);
        int oldRating = foodToRating.get(food);
        TreeSet<Entry> set = sets.get(cuisine);
        // remove the stale entry, then insert the updated one
        set.remove(new Entry(oldRating, food));
        foodToRating.put(food, newRating);
        set.add(new Entry(newRating, food));
    }

    public String highestRated(String cuisine) {
        // first() is the best entry given our comparator
        return sets.get(cuisine).first().food;
    }

    public static void main(String[] args) {
        DesignAFoodRatingSystem fr = new DesignAFoodRatingSystem(
                new String[]{"kimchi", "miso", "sushi", "moussaka", "ramen", "bulgogi"},
                new String[]{"korean", "japanese", "japanese", "greek", "japanese", "korean"},
                new int[]{9, 12, 8, 15, 14, 7});
        System.out.println(fr.highestRated("korean"));   // kimchi
        System.out.println(fr.highestRated("japanese")); // ramen
        fr.changeRating("sushi", 16);
        System.out.println(fr.highestRated("japanese")); // sushi
        fr.changeRating("ramen", 16);
        System.out.println(fr.highestRated("japanese")); // ramen (tie -> lexicographically smaller)
    }
}

/* COMPLEXITY: Time O(log n) per changeRating/highestRated, O(n log n) constructor. Space O(n).
   TIPS/GOTCHAS: The comparator must order rating DESC then name ASC so first() is the answer;
   remember to remove the old entry BEFORE updating the rating map, else remove() can't find it. */
