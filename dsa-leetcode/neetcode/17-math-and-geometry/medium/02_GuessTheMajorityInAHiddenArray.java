/*
Problem 02: Guess the Majority in a Hidden Array  [Math & Geometry | Medium]
LeetCode: 1538 - https://leetcode.com/problems/guess-the-majority-in-a-hidden-array/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There is a hidden array `nums` whose elements are all 0 or 1. You cannot read it directly.
You are given an ArrayReader with:
  - int query(int a, int b, int c, int d): for 0 <= a < b < c < d < length(), returns
      4 -> all four elements are equal,
      2 -> three equal and one different,
      0 -> two of each value.
  - int length(): the size of the array.
Return ANY index of the most frequent value. If 0 and 1 occur equally often, return -1.
You may call query() at most 2*n times where n = length().
Example:
  Hidden nums = [0,0,1,0,1,1,1,1]  -> value 1 is the majority (5 ones).
  Output: 5 (indices 2,4,6,7 are also valid; any index holding a 1).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
We cannot read elements, only compare quartets. A naive approach would try to determine the
actual bit of every index by querying many overlapping quartets, but without a fixed anchor
the query results (which only report "how alike" four indices are) are ambiguous, and the
number of queries balloons past the 2*n budget. We need a reference frame, not blind probing.

--- OPTIMAL (how I'd explain it in an interview) ---
Pick index 0 as the anchor. For every other index i, decide whether nums[i] equals nums[0].
Trick: fix three helper indices (e.g. 1,2,3) and call query(1,2,3,0) as a baseline; then for
each i (not in {1,2,3}) call query(1,2,3,i). If the result equals the baseline, nums[i]==nums[0];
otherwise it differs. For the helper indices 1,2,3 themselves, swap each out against a fixed
partner and compare. This labels every index as "same as anchor" or "different", i.e. two groups
each holding one bit-value. The larger group is the majority; return any of its indices, or -1 on
a tie. This costs about n queries (well under 2*n). Time O(n), space O(1).
*/

class GuessTheMajorityInAHiddenArray {

    // Simulated reader so the file compiles and runs standalone.
    static class ArrayReader {
        final int[] nums;
        ArrayReader(int[] nums) { this.nums = nums; }
        // Returns 4 (all same), 2 (3-1 split), or 0 (2-2 split). Permutation-invariant.
        int query(int a, int b, int c, int d) {
            int ones = nums[a] + nums[b] + nums[c] + nums[d];
            if (ones == 0 || ones == 4) return 4;
            if (ones == 1 || ones == 3) return 2;
            return 0;
        }
        int length() { return nums.length; }
    }

    public int guessMajority(ArrayReader reader) {
        int n = reader.length();

        // Helper triple {1,2,3} stays fixed; index 0 is the anchor.
        // baseFor(i) := query(1,2,3,i). Two indices i,j give the same baseFor value iff
        // nums[i]==nums[j] (because the first three terms are shared, the only difference
        // is the 4th element's bit relative to the fixed triple's parity).
        int base0 = reader.query(1, 2, 3, 0); // baseline tied to nums[0]

        boolean[] sameAsAnchor = new boolean[n];
        sameAsAnchor[0] = true;
        int countSame = 1;            // index 0
        int sameRep = 0, diffRep = -1;

        // Classify every index that is NOT part of the helper triple.
        for (int i = 4; i < n; i++) {
            boolean same = (reader.query(1, 2, 3, i) == base0);
            sameAsAnchor[i] = same;
            if (same) { countSame++; }
            else { diffRep = i; }
        }

        // Classify the helper indices 1,2,3 by swapping each one out of the triple and using
        // a partner index p (any index not equal to the three currently used). We compare the
        // anchor 0 against each helper via a shared partner so first-three terms match.
        // Compare nums[1] vs nums[0]: query(0,2,3,p) vs query(1,2,3,p) -> equal means nums[0]==nums[1].
        int p = (n > 4) ? 4 : 0; // a partner distinct from the indices being compared
        // Ensure p differs from the varying index; when n==4 we handle via direct triple logic below.
        if (n > 4) {
            classifyHelper(reader, 1, 0, 2, 3, p, sameAsAnchor);
            classifyHelper(reader, 2, 0, 1, 3, p, sameAsAnchor);
            classifyHelper(reader, 3, 0, 1, 2, p, sameAsAnchor);
        } else {
            // n == 4: only indices 0,1,2,3 exist. One query gives the split shape.
            int q = reader.query(0, 1, 2, 3);
            if (q == 0) return -1;       // 2-2 tie
            return 0;                    // 4 (all same) or 2 (3-1): index 0 is in a non-empty group
        }

        for (int i = 1; i <= 3; i++) {
            if (sameAsAnchor[i]) countSame++;
            else diffRep = i;
        }

        int countDiff = n - countSame;
        if (countSame == countDiff) return -1;
        return countSame > countDiff ? sameRep : diffRep;
    }

    // Determines whether nums[target]==nums[anchor] and records it in sameAsAnchor.
    // o1,o2 are the other two helper indices; partner p is a fixed distinct index.
    private void classifyHelper(ArrayReader reader, int target, int anchor,
                                int o1, int o2, int p, boolean[] sameAsAnchor) {
        // query(anchor,o1,o2,p) vs query(target,o1,o2,p): the three shared terms (o1,o2,p)
        // cancel out, so equal results mean nums[anchor]==nums[target].
        boolean same = reader.query(anchor, o1, o2, p) == reader.query(target, o1, o2, p);
        sameAsAnchor[target] = same;
    }

    public static void main(String[] args) {
        GuessTheMajorityInAHiddenArray sol = new GuessTheMajorityInAHiddenArray();

        // value 1 is the majority (5 ones); any index holding a 1 is acceptable.
        ArrayReader r1 = new ArrayReader(new int[]{0, 0, 1, 0, 1, 1, 1, 1});
        int ans1 = sol.guessMajority(r1);
        System.out.println("index=" + ans1 + " value=" + (ans1 >= 0 ? r1.nums[ans1] : -1)); // value 1

        // perfect tie -> -1
        ArrayReader r2 = new ArrayReader(new int[]{0, 1, 0, 1});
        System.out.println(sol.guessMajority(r2)); // -1
    }
}

/* COMPLEXITY: Time O(n) queries (~n + constant, within the 2*n budget), Space O(n) for labels.
   TIPS/GOTCHAS: query() reveals only SAMENESS of four indices, never the actual bit. Anchor on
   index 0 and chain every other index's equality through a FIXED helper triple/partner so the
   shared terms cancel. On a global 2-2 split (equal 0s and 1s) you MUST return -1. */
