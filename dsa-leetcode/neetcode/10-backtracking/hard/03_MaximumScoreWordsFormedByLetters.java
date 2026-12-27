/*
Problem 03: Maximum Score Words Formed By Letters  [Backtracking | Hard]
LeetCode: 1255 - https://leetcode.com/problems/maximum-score-words-formed-by-letters/

--- PROBLEM STATEMENT ---
Given a list of words, a list of single letters (each letter may be used at most once),
and a score array score[0..25] for letters 'a'..'z', return the maximum score of ANY valid
set of words you can form using the given letters. Each letter in `letters` can be used in
at most one word, and a word can only be used once. A word's score is the sum of score[c]
over its characters; you must be able to spell every chosen word from the remaining letters.
Constraints: 1 <= words.length, letters.length <= 14; words[i], letters[i] are lowercase;
length of each word <= 15; score.length == 26; 0 <= score[i] <= 10.

Example:
  Input:  words = ["dog","cat","dad","good"],
          letters = ['a','a','c','d','d','d','g','o','o'],
          score = [1,0,9,5,0,0,3,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0]
  Output: 23
  Explanation: pick "dad" (5+1+5=11) and "good" (3+0+0+5... = 12) for total 23; "dog"+"cat"
  is not affordable together with the others given the available letters.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Because each word is either included or excluded, the brute force enumerates all 2^N subsets
of words. For each subset, sum the letter counts required by all its words and verify none
exceed the available letter counts; if valid, compute its total score and track the maximum.
With N up to 14 that is 2^14 subsets, each costing O(total characters) to validate, which is
acceptable here but it is conceptually pure exponential enumeration with no pruning.

--- OPTIMAL (how I'd explain it in an interview) ---
This is essentially subset enumeration with backtracking and early pruning. Precompute a
26-length frequency array of available letters. Do a DFS over word index i with a "take or
skip" decision: to take a word, check we have enough of each letter, deduct them, recurse,
then add them back. Track the best score seen. The decision tree is 2^N but pruning branches
where a word can't be afforded keeps it fast, and N <= 14 makes the worst case trivial.
*/

class MaximumScoreWordsFormedByLetters {

    public int maxScoreWords(String[] words, char[] letters, int[] score) {
        int[] available = new int[26];
        for (char c : letters) available[c - 'a']++;   // count available letters
        return backtrack(words, 0, available, score);
    }

    private int backtrack(String[] words, int idx, int[] available, int[] score) {
        if (idx == words.length) return 0;             // no more words to decide on

        // Option 1: skip the current word
        int best = backtrack(words, idx + 1, available, score);

        // Option 2: try to take the current word if affordable
        int[] need = new int[26];
        int wordScore = 0;
        boolean canForm = true;
        for (char c : words[idx].toCharArray()) {
            need[c - 'a']++;
            wordScore += score[c - 'a'];
            if (need[c - 'a'] > available[c - 'a']) { // ran out of this letter
                canForm = false;
                break;
            }
        }

        if (canForm) {
            for (int k = 0; k < 26; k++) available[k] -= need[k];   // consume letters
            int take = wordScore + backtrack(words, idx + 1, available, score);
            for (int k = 0; k < 26; k++) available[k] += need[k];   // restore (backtrack)
            best = Math.max(best, take);
        }
        return best;
    }

    public static void main(String[] args) {
        MaximumScoreWordsFormedByLetters solver = new MaximumScoreWordsFormedByLetters();

        int[] score = new int[26];   // a=1, c=9, d=5, g=3, o=2 (rest 0)
        score['a' - 'a'] = 1;
        score['c' - 'a'] = 9;
        score['d' - 'a'] = 5;
        score['g' - 'a'] = 3;
        score['o' - 'a'] = 2;
        String[] words = {"dog", "cat", "dad", "good"};
        char[] letters = {'a', 'a', 'c', 'd', 'd', 'd', 'g', 'o', 'o'};
        System.out.println("Test 1 -> " + solver.maxScoreWords(words, letters, score)); // expect 23

        int[] score2 = new int[26];  // a=4, b=4, c=4, x=5, z=10
        score2['a' - 'a'] = 4; score2['b' - 'a'] = 4; score2['c' - 'a'] = 4;
        score2['x' - 'a'] = 5; score2['z' - 'a'] = 10;
        String[] words2 = {"xxxz", "ax", "bx", "cx"};
        char[] letters2 = {'z', 'a', 'b', 'c', 'x', 'x', 'x'};
        System.out.println("Test 2 -> " + solver.maxScoreWords(words2, letters2, score2)); // expect 27
    }
}

/* COMPLEXITY: Time O(2^N * L) where N = #words and L = max word length (per-word letter accounting), Space O(N) recursion + O(26) counts.
   TIPS/GOTCHAS: A word is all-or-nothing; check letter availability against the SHARED pool and always restore counts on backtrack. */
