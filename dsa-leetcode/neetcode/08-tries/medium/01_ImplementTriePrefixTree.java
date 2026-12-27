/*
Problem 01: Implement Trie Prefix Tree  [Tries | Medium]
LeetCode: 208 - https://leetcode.com/problems/implement-trie-prefix-tree/

--- PROBLEM STATEMENT ---
A trie (pronounced "try") or prefix tree is a tree data structure used to efficiently
store and retrieve keys in a set of strings. Implement the Trie class:
  - Trie()                 Initializes the trie object.
  - void insert(String w)  Inserts the string w into the trie.
  - boolean search(String w) Returns true if w is in the trie (was inserted earlier).
  - boolean startsWith(String p) Returns true if a previously inserted string has prefix p.

Constraints:
  - 1 <= word.length, prefix.length <= 2000
  - word and prefix consist only of lowercase English letters ('a'..'z').
  - At most 3 * 10^4 calls in total to insert, search, and startsWith.

Worked example:
  Input:  insert("apple"); search("apple"); search("app"); startsWith("app"); insert("app"); search("app");
  Output: true, false, true, (insert), true
  Explanation: "app" is not a full word until inserted, but it IS a prefix of "apple".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Store every inserted word in a HashSet<String>. search() is an O(1) average set lookup.
But startsWith(p) has no fast path: you must scan every stored word and test word.startsWith(p),
which is O(N * L) per query where N is number of words and L is word length. With up to 3*10^4
calls that linear scan per prefix query is wasteful and does not exploit shared prefixes.

--- OPTIMAL (how I'd explain it in an interview) ---
Build an actual prefix tree. Each node has 26 child slots (one per lowercase letter) and an
isEnd flag marking that a complete word terminates here. To insert, walk character by character
creating missing children, then set isEnd on the final node. search/startsWith both walk the same
path; search additionally requires the final node's isEnd to be true, while startsWith only needs
the path to exist. Every operation is O(L) time, independent of how many words are stored, and
shared prefixes are stored exactly once.
*/

class ImplementTriePrefixTree {

    // Hand-rolled trie node: 26 children (a-z) + end-of-word marker.
    static class TrieNode {
        TrieNode[] children = new TrieNode[26]; // index = c - 'a'
        boolean isEnd = false;                  // true if a word ends at this node
    }

    private final TrieNode root;

    public ImplementTriePrefixTree() {
        root = new TrieNode(); // empty root represents the empty prefix
    }

    // Insert word: create nodes along the path, mark the last as end-of-word.
    public void insert(String word) {
        TrieNode cur = root;
        for (int i = 0; i < word.length(); i++) {
            int idx = word.charAt(i) - 'a';      // map char to 0..25
            if (cur.children[idx] == null) {     // create child if missing
                cur.children[idx] = new TrieNode();
            }
            cur = cur.children[idx];             // descend
        }
        cur.isEnd = true;                        // a full word terminates here
    }

    // Helper: walk the trie following prefix; return the node where it ends, or null.
    private TrieNode walk(String s) {
        TrieNode cur = root;
        for (int i = 0; i < s.length(); i++) {
            int idx = s.charAt(i) - 'a';
            if (cur.children[idx] == null) return null; // path breaks -> not present
            cur = cur.children[idx];
        }
        return cur;
    }

    // search: path must exist AND terminal node must be an end-of-word.
    public boolean search(String word) {
        TrieNode node = walk(word);
        return node != null && node.isEnd;
    }

    // startsWith: path must merely exist (no isEnd requirement).
    public boolean startsWith(String prefix) {
        return walk(prefix) != null;
    }

    public static void main(String[] args) {
        ImplementTriePrefixTree trie = new ImplementTriePrefixTree();
        trie.insert("apple");
        System.out.println(trie.search("apple"));     // true
        System.out.println(trie.search("app"));       // false (prefix, not a word)
        System.out.println(trie.startsWith("app"));   // true
        trie.insert("app");
        System.out.println(trie.search("app"));       // true (now inserted)
    }
}

/* COMPLEXITY: Time O(L) per insert/search/startsWith (L = key length); Space O(total chars * 26).
   TIPS/GOTCHAS: search needs isEnd true; startsWith does not. Use a 26-array (fast) for lowercase
   only, or a HashMap<Character,Node> for arbitrary alphabets. */
