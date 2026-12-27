/*
Problem 01: Word Search II  [Tries | Hard]
LeetCode: 212 - https://leetcode.com/problems/word-search-ii/

--- PROBLEM STATEMENT ---
Given an m x n board of characters and a list of strings 'words', return all
words on the board. Each word must be constructed from letters of sequentially
adjacent cells (horizontally or vertically neighboring). The same cell may NOT
be used more than once in a single word.

Constraints:
  - m == board.length, n == board[i].length, 1 <= m, n <= 12
  - board[i][j] is a lowercase English letter.
  - 1 <= words.length <= 3 * 10^4
  - 1 <= words[i].length <= 10
  - All words[i] are unique.

Example:
  Input: board = [["o","a","a","n"],
                  ["e","t","a","e"],
                  ["i","h","k","r"],
                  ["i","f","l","v"]],
         words = ["oath","pea","eat","rain"]
  Output: ["eat","oath"]   (order not important)

--- BRUTE FORCE (approach only, NO code) ---
For each word, run a DFS from every board cell trying to match the word
character by character along adjacent cells, marking visited cells. This is
O(W * m * n * 4^L) where W = number of words and L = max word length, because
each word independently re-explores the whole board. With 30k words this is far
too slow and repeats a huge amount of overlapping prefix work between words that
share common starting letters.

--- OPTIMAL (how I'd explain it in an interview) ---
Build a Trie of all the words first, then run ONE DFS over the board. At each
cell we walk down the Trie in lockstep with the board path: if the current
letter isn't a child in the Trie, we prune the entire branch immediately. When
a Trie node carries a complete word we add it to the results. Key tricks: store
the full word on the terminal node so we don't rebuild strings, mark cells with
a sentinel ('#') during recursion to avoid reuse, and prune the Trie by nulling
out terminal flags / leaf nodes once collected so repeated suffixes don't get
re-reported. This shares all common-prefix exploration across words.
*/

import java.util.ArrayList;
import java.util.List;

class WordSearchII {

    // --- Hand-built Trie node ---
    static class TrieNode {
        TrieNode[] children = new TrieNode[26]; // a..z
        String word = null;                     // non-null on a node ending a word
    }

    private TrieNode root;
    private List<String> result;

    public List<String> findWords(char[][] board, String[] words) {
        result = new ArrayList<>();
        root = buildTrie(words);

        int rows = board.length, cols = board[0].length;
        // Start a DFS from every cell; the Trie prunes dead branches fast.
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                dfs(board, r, c, root);
            }
        }
        return result;
    }

    private TrieNode buildTrie(String[] words) {
        TrieNode r = new TrieNode();
        for (String w : words) {
            TrieNode node = r;
            for (char ch : w.toCharArray()) {
                int idx = ch - 'a';
                if (node.children[idx] == null) node.children[idx] = new TrieNode();
                node = node.children[idx];
            }
            node.word = w; // store the whole word at its terminal node
        }
        return r;
    }

    private void dfs(char[][] board, int r, int c, TrieNode parent) {
        // Bounds / visited check.
        if (r < 0 || c < 0 || r >= board.length || c >= board[0].length) return;
        char ch = board[r][c];
        if (ch == '#') return; // already used in this path

        TrieNode node = parent.children[ch - 'a'];
        if (node == null) return; // no word in the Trie continues with this letter -> prune

        if (node.word != null) {
            result.add(node.word); // found a complete word
            node.word = null;       // de-duplicate so we don't report it again
        }

        // Mark current cell as visited, then explore 4 neighbors.
        board[r][c] = '#';
        dfs(board, r + 1, c, node);
        dfs(board, r - 1, c, node);
        dfs(board, r, c + 1, node);
        dfs(board, r, c - 1, node);
        board[r][c] = ch; // restore (backtrack)
    }

    public static void main(String[] args) {
        WordSearchII sol = new WordSearchII();
        char[][] board = {
            {'o','a','a','n'},
            {'e','t','a','e'},
            {'i','h','k','r'},
            {'i','f','l','v'}
        };
        String[] words = {"oath","pea","eat","rain"};
        System.out.println(sol.findWords(board, words)); // expect [oath, eat] in some order

        char[][] board2 = {{'a','b'},{'c','d'}};
        System.out.println(new WordSearchII().findWords(board2, new String[]{"abcb"})); // expect []
    }
}

/* COMPLEXITY: Time O(m*n*4^(L-1)) worst case for the single board DFS, plus
   O(total chars) to build the Trie; Space O(total chars in words) for the Trie.
   TIPS/GOTCHAS: Store the full word on the terminal node (no string rebuilding),
   and null it out after collecting to avoid duplicate results across paths. */
