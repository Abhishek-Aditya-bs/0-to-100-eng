/*
Problem 05: Design Search Autocomplete System  [Tries | Hard]
LeetCode: 642 - https://leetcode.com/problems/design-search-autocomplete-system/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a search autocomplete system for a search engine. Users may input a
sentence (ending each with the special char '#'). You are given a history of
sentences and their corresponding times (how often each was typed before).

Implement:
  - AutocompleteSystem(String[] sentences, int[] times): initialize with the
      historical sentences and their counts.
  - List<String> input(char c): the user types one character c.
      * If c == '#': the current sentence is finished. Record/increment it in
        history, reset the current input, and return an empty list.
      * Otherwise: append c to the current input and return the TOP 3 historical
        sentences that have the current input as a PREFIX. Rank by count
        (hottest) DESCENDING; break ties by ASCII order ASCENDING. Return fewer
        than 3 if not enough matches.

Constraints:
  - Sentences contain lowercase letters and spaces ' ' only (no other punct).
  - 1 <= sentences.length == times.length; counts are positive.
  - Up to ~100 calls; sentence length up to ~100.

Example:
  init: sentences = ["i love you","island","iroman","i love leetcode"],
        times     = [5,3,2,2]
  input('i')  -> ["i love you","island","i love leetcode"]   (top 3 by count, tie by ASCII)
  input(' ')  -> ["i love you","i love leetcode"]
  input('a')  -> []   (no sentence has prefix "i a")
  input('#')  -> []   ("i a" recorded with count 1; input reset)

--- BRUTE FORCE (approach only, NO code) ---
Keep a HashMap from sentence -> count. On every input char, build the current
prefix string, then iterate over EVERY sentence in the map, check startsWith,
collect matches, sort all of them, and take the top 3. Each input char is
O(M * L + M log M) where M = number of distinct sentences and L = sentence
length. Re-scanning and re-sorting the entire history on every single keystroke
is wasteful, especially since consecutive keystrokes only narrow the same prefix.

--- OPTIMAL (how I'd explain it in an interview) ---
Store all sentences in a Trie where each edge is a character (lowercase letters,
space, and we treat the terminal via a stored sentence string + its count). As
the user types, walk down the Trie following the current prefix, keeping a
pointer at the node representing the prefix; if at any point the child is
missing, we know there are zero matches and short-circuit. To produce results we
DFS from the current node collecting all (sentence,count) terminals beneath it,
then pick the top 3 by (count desc, ASCII asc). On '#', we insert/increment the
just-typed sentence into the Trie and reset state. The Trie confines each search
to the relevant subtree instead of the whole history.
*/

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

class DesignSearchAutocompleteSystem {

    // --- Hand-built Trie node ---
    static class TrieNode {
        // 27 children: 0..25 = 'a'..'z', 26 = ' ' (space)
        TrieNode[] children = new TrieNode[27];
        String sentence = null; // non-null at a terminal node = the full sentence
        int count = 0;          // how many times this sentence was typed
    }

    private final TrieNode root = new TrieNode();
    private TrieNode current;          // node for the prefix typed so far ('null' = dead branch)
    private StringBuilder typed;       // the current sentence being typed

    public DesignSearchAutocompleteSystem(String[] sentences, int[] times) {
        for (int i = 0; i < sentences.length; i++) {
            insert(sentences[i], times[i]);
        }
        current = root;
        typed = new StringBuilder();
    }

    // Map a char to its child index (space -> 26).
    private int idx(char c) {
        return c == ' ' ? 26 : c - 'a';
    }

    // Insert a sentence with the given count (adds to any existing count).
    private void insert(String sentence, int cnt) {
        TrieNode node = root;
        for (int i = 0; i < sentence.length(); i++) {
            int j = idx(sentence.charAt(i));
            if (node.children[j] == null) node.children[j] = new TrieNode();
            node = node.children[j];
        }
        node.sentence = sentence;
        node.count += cnt;
    }

    public List<String> input(char c) {
        if (c == '#') {
            // Finish the sentence: record it (count +1) and reset.
            insert(typed.toString(), 1);
            current = root;
            typed = new StringBuilder();
            return new ArrayList<>();
        }

        typed.append(c);
        // Advance the prefix pointer; if the branch is dead, stay null (no matches).
        if (current != null) current = current.children[idx(c)];
        if (current == null) return new ArrayList<>();

        // Collect every sentence in the subtree under the current prefix.
        List<TrieNode> matches = new ArrayList<>();
        collect(current, matches);

        // Pick top 3 by count DESC, then ASCII ASC, using a bounded heap.
        // Comparator orders "worst" at the head so we can poll it out when size > 3.
        PriorityQueue<TrieNode> pq = new PriorityQueue<>((a, b) -> {
            if (a.count != b.count) return a.count - b.count;          // lower count = worse
            return b.sentence.compareTo(a.sentence);                   // larger ASCII = worse
        });
        for (TrieNode n : matches) {
            pq.offer(n);
            if (pq.size() > 3) pq.poll(); // drop the current worst
        }

        // Heap has the best (up to) 3 with worst on top; reverse into final order.
        LinkedListResult res = new LinkedListResult();
        while (!pq.isEmpty()) res.pushFront(pq.poll().sentence);
        return res.toList();
    }

    // DFS gather all terminal sentences under 'node'.
    private void collect(TrieNode node, List<TrieNode> out) {
        if (node == null) return;
        if (node.sentence != null) out.add(node);
        for (TrieNode child : node.children) {
            if (child != null) collect(child, out);
        }
    }

    // Tiny helper to reverse the heap output into best-first order.
    private static class LinkedListResult {
        private final java.util.LinkedList<String> ll = new java.util.LinkedList<>();
        void pushFront(String s) { ll.addFirst(s); }
        List<String> toList() { return new ArrayList<>(ll); }
    }

    public static void main(String[] args) {
        DesignSearchAutocompleteSystem ac = new DesignSearchAutocompleteSystem(
            new String[]{"i love you", "island", "iroman", "i love leetcode"},
            new int[]{5, 3, 2, 2});

        System.out.println(ac.input('i')); // [i love you, island, i love leetcode]
        System.out.println(ac.input(' ')); // [i love you, i love leetcode]
        System.out.println(ac.input('a')); // []
        System.out.println(ac.input('#')); // []  (records "i a")

        // After recording, type "i a" again to confirm it now appears.
        ac.input('i'); ac.input(' '); System.out.println(ac.input('a')); // [i a]
    }
}

/* COMPLEXITY: init O(total chars). Each input char: O(P) to advance + O(S) to DFS
   the subtree (S = chars under the prefix) + O(M log 3) heap selection (M = matches).
   Space O(total chars) for the Trie. TIPS/GOTCHAS: handle ' ' as a 27th child;
   tie-break is count DESC then ASCII ASC; '#' both records the sentence and resets. */
