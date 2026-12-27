/*
Problem 13: Single-Row Keyboard  [Arrays & Hashing | Easy]
LeetCode: 1165 - https://leetcode.com/problems/single-row-keyboard/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A special keyboard has all 26 keys laid out in a single row. You are given a string
keyboard of length 26 giving the layout (keyboard[i] is the letter at index i, each of
the 26 lowercase letters appears exactly once). Your finger starts at index 0. To type
a character you move your finger to that character's index; moving from index i to j
costs |i - j|. Given a string word, return the total time to type it with one finger.

Constraints:
- keyboard.length == 26, each lowercase letter appears exactly once.
- 1 <= word.length <= 1e4, word contains only letters present on the keyboard.

Example:
  Input:  keyboard = "abcdefghijklmnopqrstuvwxyz", word = "cba"
  Output: 4
  Explanation: 0->2 (type 'c', cost 2), 2->1 ('b', cost 1), 1->0 ('a', cost 1) = 4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each character of word I'd find its position on the keyboard by scanning the
keyboard string until I hit that letter, add the absolute distance from my current
finger position, and update the finger. The scan-per-character makes it O(26 * m) for
a word of length m. It works but repeatedly searches the 26-char layout for every typed
character, which we can avoid.

--- OPTIMAL (how I'd explain it in an interview) ---
Precompute each letter's index once into a 26-slot array pos[c - 'a'] = index. Then walk
word, and for each character add |pos[c] - finger| to the running total and move the
finger to pos[c]. Each lookup is O(1), so total time is O(26 + m) ~ O(m) with O(1) (constant
26) extra space. The key insight is amortizing the layout lookup into a single pass.
*/

class SingleRowKeyboard {
    public int calculateTime(String keyboard, String word) {
        // pos[letter] = its index on the keyboard, computed once.
        int[] pos = new int[26];
        for (int i = 0; i < keyboard.length(); i++) {
            pos[keyboard.charAt(i) - 'a'] = i;
        }

        int time = 0;        // accumulated movement cost
        int finger = 0;      // finger starts at index 0
        for (int k = 0; k < word.length(); k++) {
            int target = pos[word.charAt(k) - 'a']; // O(1) lookup of where this letter is
            time += Math.abs(target - finger);       // cost to move there
            finger = target;                          // finger now rests on this key
        }
        return time;
    }

    public static void main(String[] args) {
        SingleRowKeyboard sol = new SingleRowKeyboard();
        System.out.println(sol.calculateTime("abcdefghijklmnopqrstuvwxyz", "cba"));   // 4
        System.out.println(sol.calculateTime("pqrstuvwxyzabcdefghijklmno", "leetcode")); // 73
    }
}

/* COMPLEXITY: Time O(n) for word length n, Space O(1) (fixed 26).  TIPS/GOTCHAS: Finger
   starts at index 0; remember to update the current position after each keystroke. */
