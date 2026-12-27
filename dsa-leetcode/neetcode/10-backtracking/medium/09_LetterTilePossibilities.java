/*
Problem 09: Letter Tile Possibilities  [Backtracking | Medium]
LeetCode: 1079 - https://leetcode.com/problems/letter-tile-possibilities/

--- PROBLEM STATEMENT ---
You have `n` tiles, where each tile has one letter `tiles[i]` printed on it.
Return the number of possible NON-EMPTY sequences of letters you can make using
the letters printed on those tiles. (Sequences of different lengths and different
orderings count separately; tiles cannot be reused beyond their available count.)

Constraints:
- 1 <= tiles.length <= 7
- tiles consists of uppercase English letters.

Example:
  Input:  tiles = "AAB"
  Output: 8
  Explanation: "A","B","AA","AB","BA","AAB","ABA","BAA" -> 8 sequences.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all permutations of every subset/multiset of the tiles, collect each
generated string into a hash set to remove duplicates (duplicate letters cause
repeated strings), and return the set size. This works for small n but creates
many duplicate strings before deduping and pays hashing/string-build overhead.
Time is roughly O(sum over k of P(n,k)) with extra space for the set.

--- OPTIMAL (how I'd explain it in an interview) ---
Count the frequency of each letter (26 buckets) instead of tracking individual
tiles. Backtrack over letters: for each letter with remaining count > 0, "use"
one (decrement count) — that itself is a new valid sequence so increment the
answer — recurse to extend it, then restore the count. Because we branch by
DISTINCT letter (not by tile index), identical letters are never permuted into
duplicate strings, so no dedup set is needed. The frequency array is the key to
avoiding duplicates cleanly.
*/

class LetterTilePossibilities {
    public int numTilePossibilities(String tiles) {
        int[] count = new int[26];                  // frequency of each letter
        for (char c : tiles.toCharArray()) count[c - 'A']++;
        return backtrack(count);
    }

    private int backtrack(int[] count) {
        int total = 0;
        for (int i = 0; i < 26; i++) {
            if (count[i] == 0) continue;             // no tiles of this letter left
            total++;                                 // using this letter forms a new sequence
            count[i]--;                              // choose one tile of letter i
            total += backtrack(count);               // extend the sequence further
            count[i]++;                              // un-choose (restore)
        }
        return total;
    }

    public static void main(String[] args) {
        LetterTilePossibilities s = new LetterTilePossibilities();
        System.out.println(s.numTilePossibilities("AAB"));  // 8
        System.out.println(s.numTilePossibilities("AAABBC")); // 188
        System.out.println(s.numTilePossibilities("V"));     // 1
    }
}

/* COMPLEXITY: Time O(sum_k P(distinct letters, k)) ~ exponential but tiny for
   n<=7; Space O(26) counts + O(n) recursion depth.
   TIPS/GOTCHAS: Iterating over the 26-letter frequency array (not tile indices)
   inherently avoids duplicate sequences — no HashSet required. Count each chosen
   letter as a sequence BEFORE recursing. */
