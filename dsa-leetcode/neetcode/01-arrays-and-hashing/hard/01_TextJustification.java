/*
Problem 01: Text Justification  [Arrays & Hashing | Hard]
LeetCode: 68 - https://leetcode.com/problems/text-justification/

--- PROBLEM STATEMENT ---
Given an array of strings words and a width maxWidth, format the text so that each
line has EXACTLY maxWidth characters and is fully (left and right) justified.
Rules:
  - Greedily pack as many words as fit on each line (words separated by >=1 space).
  - Distribute extra spaces between words as evenly as possible. If spaces don't
    divide evenly, the LEFTmost gaps get the extra space(s).
  - A line with a single word, and the LAST line, are LEFT-justified: words have a
    single space between them and the remaining width is padded on the right.
Constraints: 1 <= words.length <= 300; 1 <= words[i].length <= 20;
             1 <= maxWidth <= 100; words[i].length <= maxWidth.

Example:
  Input:  words = ["This","is","an","example","of","text","justification."], maxWidth = 16
  Output: ["This    is    an", "example  of text", "justification.  "]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There is no real "brute force" alternative: the greedy packing IS the required
strategy. A naive person might try to first split words into lines and only later
worry about spacing, possibly recomputing line widths repeatedly, or building each
line by string concatenation in a loop which is O(maxWidth) churn per insertion.
The complexity stays roughly O(total characters) but sloppy implementations re-scan
words multiple times. The hard part is purely the casework, not the asymptotics.

--- OPTIMAL (how I'd explain it in an interview) ---
Single pass: keep collecting words into the current line while the running length
(sum of word lengths + minimum one space between them) stays <= maxWidth. When the
next word would overflow, flush the line. For a flushed line with k words, there are
(k-1) gaps and (maxWidth - sumOfWordLengths) spaces to distribute; give each gap
base = total/(k-1) spaces and add one extra to the leftmost (total % (k-1)) gaps.
Single-word lines and the final line are left-justified (one space between, pad the
rest on the right). This runs in O(total characters) time.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class TextJustification {

    public List<String> fullJustify(String[] words, int maxWidth) {
        List<String> res = new ArrayList<>();
        int n = words.length;
        int i = 0;

        while (i < n) {
            // Greedily find how many words fit on this line starting at i.
            int j = i;
            int lineLen = 0; // sum of word lengths only (no spaces yet)
            // Each extra word needs at least 1 space before it: required = lineLen + count + words[j].length
            while (j < n && lineLen + words[j].length() + (j - i) <= maxWidth) {
                lineLen += words[j].length();
                j++;
            }
            int wordCount = j - i;           // number of words on this line
            int totalSpaces = maxWidth - lineLen; // all spaces we must place

            StringBuilder sb = new StringBuilder();
            boolean isLastLine = (j == n);

            if (wordCount == 1 || isLastLine) {
                // Left-justify: single space between words, pad remainder on the right.
                for (int k = i; k < j; k++) {
                    if (k > i) sb.append(' ');
                    sb.append(words[k]);
                }
                while (sb.length() < maxWidth) sb.append(' '); // right padding
            } else {
                // Fully justify: distribute spaces across (wordCount - 1) gaps.
                int gaps = wordCount - 1;
                int base = totalSpaces / gaps;       // every gap gets at least this
                int extra = totalSpaces % gaps;      // leftmost 'extra' gaps get +1
                for (int k = i; k < j; k++) {
                    sb.append(words[k]);
                    if (k < j - 1) {                 // not the last word -> add a gap
                        int spaces = base + (k - i < extra ? 1 : 0);
                        for (int s = 0; s < spaces; s++) sb.append(' ');
                    }
                }
            }
            res.add(sb.toString());
            i = j; // move to the next line
        }
        return res;
    }

    public static void main(String[] args) {
        TextJustification t = new TextJustification();

        String[] w1 = {"This", "is", "an", "example", "of", "text", "justification."};
        System.out.println("Test 1: " + t.fullJustify(w1, 16));
        // Expect: [This    is    an, example  of text, justification.  ]

        String[] w2 = {"What", "must", "be", "acknowledgment", "shall", "be"};
        System.out.println("Test 2: " + t.fullJustify(w2, 16));
        // Expect: [What   must   be, acknowledgment  , shall be        ]
    }
}

/* COMPLEXITY: Time O(total chars across all words), Space O(maxWidth) per line (+ output).
   TIPS/GOTCHAS: Last line and single-word lines are LEFT-justified, not fully justified.
   When distributing spaces, the LEFTMOST gaps receive the extra space(s). */
