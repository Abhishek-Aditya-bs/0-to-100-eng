/*
Problem 41: Number of Pairs of Interchangeable Rectangles  [Arrays & Hashing | Medium]
LeetCode: 2001 - https://leetcode.com/problems/number-of-pairs-of-interchangeable-rectangles/

--- PROBLEM STATEMENT ---
You are given a 0-indexed 2D integer array rectangles where rectangles[i] = [width_i, height_i].
Two rectangles i and j (i < j) are interchangeable if they have the same width-to-height ratio,
i.e. width_i / height_i == width_j / height_j using REAL (decimal) division, not integer division.
Return the number of pairs of interchangeable rectangles.
Constraints: 1 <= n <= 10^5; rectangles[i].length == 2; 1 <= width_i, height_i <= 10^5.
Example: Input rectangles = [[4,8],[3,6],[10,20],[15,30]]  Output 6
  (all four share ratio 1/2, so C(4,2) = 6 pairs).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Compare every pair (i, j) and check whether width_i * height_j == height_i * width_j
(cross-multiplication avoids floating point). Count the matches. That is O(n^2) time which
with n up to 10^5 means ~10^10 operations, far too slow. The check itself is correct but the
quadratic scan over all pairs is the bottleneck.

--- OPTIMAL (how I'd explain it in an interview) ---
Group rectangles by their ratio. Reduce each width/height to lowest terms by dividing both by
their GCD, and use that reduced pair as a hash key (a long like w*BIG + h, or a string). As I
scan left to right I keep a count of how many earlier rectangles already share this exact key;
each such earlier rectangle forms a new interchangeable pair with the current one, so I add the
running count to the answer, then increment the count for this key. One pass, O(n) time.
*/

import java.util.HashMap;
import java.util.Map;

class NumberOfPairsOfInterchangeableRectangles {

    public long interchangeableRectangles(int[][] rectangles) {
        // Map from reduced ratio (encoded as long) -> how many rectangles seen so far with that ratio
        Map<Long, Long> ratioCount = new HashMap<>();
        long pairs = 0;

        for (int[] r : rectangles) {
            int w = r[0], h = r[1];
            int g = gcd(w, h);          // reduce the fraction to lowest terms
            w /= g;
            h /= g;
            // Encode the reduced pair (w, h) into a single key; h <= 10^5 fits in a long offset
            long key = (long) w * 100001L + h;

            long seen = ratioCount.getOrDefault(key, 0L);
            pairs += seen;               // each earlier match pairs with the current rectangle
            ratioCount.put(key, seen + 1);
        }
        return pairs;
    }

    // Standard Euclidean GCD
    private int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    public static void main(String[] args) {
        NumberOfPairsOfInterchangeableRectangles sol = new NumberOfPairsOfInterchangeableRectangles();

        int[][] ex1 = {{4, 8}, {3, 6}, {10, 20}, {15, 30}};
        System.out.println(sol.interchangeableRectangles(ex1)); // 6

        int[][] ex2 = {{4, 5}, {7, 8}};
        System.out.println(sol.interchangeableRectangles(ex2)); // 0
    }
}

/* COMPLEXITY: Time O(n) (GCD is ~O(log(max)) per rectangle), Space O(n) for the map.
   TIPS/GOTCHAS: Use GCD-reduced integer keys (not doubles) to avoid floating-point precision bugs;
   the answer can exceed int range, so accumulate pairs in a long. */
