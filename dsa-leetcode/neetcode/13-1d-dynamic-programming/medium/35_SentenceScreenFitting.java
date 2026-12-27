/*
Problem 35: Sentence Screen Fitting  [1-D Dynamic Programming | Medium]
LeetCode: 418 - https://leetcode.com/problems/sentence-screen-fitting/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a rows x cols screen and a sentence represented as a list of words, return
the number of times the given sentence can be fitted on the screen.
Rules:
  - Word order must stay unchanged; a word cannot be split across two lines.
  - Exactly one space separates two consecutive words on the same line.
Constraints: 1 <= sentence.length <= 100, 1 <= sentence[i].length <= 10,
sentence[i] is lowercase letters, 1 <= rows, cols <= 2e4.

Worked example:
  Input:  sentence = ["a","bcd","e"], rows = 3, cols = 6
  Output: 2
  Screen ('-' = blank):
    a-bcd-
    e-a---
    bcd-e-
  The full sentence "a bcd e" fits twice across the 3 rows.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate column by column: walk each of the rows tracking the current word index,
placing one word at a time (with its trailing space) only if it fits in the
remaining columns of the row. Counting a completed pass of the sentence increments
the answer. This is roughly O(rows * cols) in the worst case (cols up to 2e4),
which is acceptable but wasteful because each row re-walks word placement.

--- OPTIMAL (how I'd explain it in an interview) ---
Concatenate the sentence into one string s with a trailing space ("a bcd e "), so
its length L is the cost (chars + space) of one full sentence. Maintain a single
counter k = total characters placed so far. For each row, advance k by cols, then
greedily back off: if s[k % L] is a space, that word boundary lands cleanly, just
skip the space (k++); otherwise we cut a word mid-way, so walk k backward until the
previous char is a space. After processing all rows, k / L is how many complete
sentences were placed. This is O(rows + L) time, O(L) space - independent of cols
beyond the per-row constant work.
*/

class SentenceScreenFitting {

    public int wordsTyping(String[] sentence, int rows, int cols) {
        // One full pass of the sentence as a space-joined string with a trailing space.
        StringBuilder sb = new StringBuilder();
        for (String w : sentence) sb.append(w).append(' ');
        String s = sb.toString();
        int len = s.length(); // cost (incl. trailing space) of placing one full sentence

        int k = 0; // running count of characters placed across the whole screen
        for (int r = 0; r < rows; r++) {
            // Tentatively place cols characters on this row.
            k += cols;

            if (s.charAt(k % len) == ' ') {
                // Landed exactly on a word boundary: consume that trailing space.
                k++;
            } else {
                // We split a word -> back up to the start of that word.
                while (k > 0 && s.charAt((k - 1) % len) != ' ') {
                    k--;
                }
            }
        }

        // Each complete sentence costs `len` characters.
        return k / len;
    }

    public static void main(String[] args) {
        SentenceScreenFitting s = new SentenceScreenFitting();
        System.out.println(s.wordsTyping(new String[]{"hello","world"}, 2, 8));        // 1
        System.out.println(s.wordsTyping(new String[]{"a","bcd","e"}, 3, 6));          // 2
        System.out.println(s.wordsTyping(new String[]{"i","had","apple","pie"}, 4, 5)); // 1
    }
}

/* COMPLEXITY: Time O(rows + L) where L = total sentence char length, Space O(L).
   TIPS/GOTCHAS: The trailing space in s is what makes the boundary check work.
   Back-off loop handles words that span the row edge; k/len at the end is the count. */
