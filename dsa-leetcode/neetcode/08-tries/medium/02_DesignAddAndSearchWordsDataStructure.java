/*
Problem 02: Design Add And Search Words Data Structure  [Tries | Medium]
LeetCode: 211 - https://leetcode.com/problems/design-add-and-search-words-data-structure/

--- PROBLEM STATEMENT ---
Design a data structure that supports adding new words and finding if a string matches any
previously added string. Implement the WordDictionary class:
  - WordDictionary()             Initializes the object.
  - void addWord(String word)    Adds word to the data structure (can be matched later).
  - boolean search(String word)  Returns true if there is any added string that equals word,
                                  where word may contain '.' wildcards. A '.' can match ANY one letter.

Constraints:
  - 1 <= word.length <= 25
  - word in addWord consists of lowercase English letters.
  - word in search consists of '.' or lowercase English letters.
  - At most 2 '.' characters when searching (in the original constraints, search words are short).
  - At most 10^4 calls to addWord and search.

Worked example:
  Input:  addWord("bad"); addWord("dad"); addWord("mad");
          search("pad"); search("bad"); search(".ad"); search("b..");
  Output: false, true, true, true
  Explanation: ".ad" matches bad/dad/mad; "b.." matches bad.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep all added words in a list. For each search, scan every stored word of the same length and
compare character by character, treating '.' as a wildcard that matches anything. That is
O(N * L) per query with N words of length L. With up to 10^4 calls this re-scans the whole
corpus on every wildcard query and ignores shared prefixes entirely.

--- OPTIMAL (how I'd explain it in an interview) ---
Store words in a trie with an isEnd flag. addWord is a normal O(L) trie insert. search uses
DFS over the trie: for a normal character follow that single child; for a '.' wildcard recurse
into ALL 26 children. When we consume the whole search string we return whether the current
node is an end-of-word. The wildcard branching is what forces recursion instead of a simple
loop; in the worst case (all dots) it explores up to 26^L paths, but with bounded dots and
short words it is fast in practice.
*/

class DesignAddAndSearchWordsDataStructure {

    // Hand-rolled trie node: 26 lowercase children + end-of-word flag.
    static class TrieNode {
        TrieNode[] children = new TrieNode[26];
        boolean isEnd = false;
    }

    private final TrieNode root;

    public DesignAddAndSearchWordsDataStructure() {
        root = new TrieNode();
    }

    // Standard trie insert.
    public void addWord(String word) {
        TrieNode cur = root;
        for (int i = 0; i < word.length(); i++) {
            int idx = word.charAt(i) - 'a';
            if (cur.children[idx] == null) cur.children[idx] = new TrieNode();
            cur = cur.children[idx];
        }
        cur.isEnd = true;
    }

    // Public search delegates to DFS starting at the root, index 0.
    public boolean search(String word) {
        return dfs(word, 0, root);
    }

    // DFS that handles '.' wildcards by branching into every child.
    private boolean dfs(String word, int i, TrieNode node) {
        if (node == null) return false;
        if (i == word.length()) return node.isEnd; // consumed whole word -> must end here

        char c = word.charAt(i);
        if (c == '.') {
            // Wildcard: try every existing child; succeed if any path matches the rest.
            for (TrieNode child : node.children) {
                if (child != null && dfs(word, i + 1, child)) return true;
            }
            return false;
        } else {
            // Concrete letter: follow only that child.
            return dfs(word, i + 1, node.children[c - 'a']);
        }
    }

    public static void main(String[] args) {
        DesignAddAndSearchWordsDataStructure wd = new DesignAddAndSearchWordsDataStructure();
        wd.addWord("bad");
        wd.addWord("dad");
        wd.addWord("mad");
        System.out.println(wd.search("pad"));  // false
        System.out.println(wd.search("bad"));  // true
        System.out.println(wd.search(".ad"));  // true (matches bad/dad/mad)
        System.out.println(wd.search("b.."));  // true (matches bad)
    }
}

/* COMPLEXITY: addWord O(L). search O(L) when no dots; up to O(26^d * L) with d wildcards.
   Space O(total chars * 26). TIPS/GOTCHAS: at end-of-string check isEnd, not just node != null.
   '.' must recurse over ALL children, not skip one node. */
