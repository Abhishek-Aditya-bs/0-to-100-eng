/*
Problem 05: Design File System  [Tries | Medium]
LeetCode: 1166 - https://leetcode.com/problems/design-file-system/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a file system that lets you create new paths and associate them with different integer
values. The path is a string of one or more lowercase concatenated components separated by '/',
e.g. "/leetcode" and "/leetcode/problems" are valid, while an empty string "" and "/" are not.
Implement the FileSystem class:
  - FileSystem()
  - boolean createPath(String path, int value)
        Creates a new path and associates value to it, if possible, and returns true.
        Returns false if the path ALREADY exists, OR if its PARENT path does NOT exist.
        Note that the parent path is everything up to the last "/", and the root "/" has no parent.
  - int get(String path)
        Returns the value associated with path, or -1 if the path does not exist.

Constraints:
  - 2 <= path.length <= 100
  - 1 <= value <= 10^9
  - Each path is valid and consists of lowercase letters and '/'.
  - At most 10^4 calls in total to createPath and get.

Worked example:
  Input:  createPath("/a", 1); get("/a");
          createPath("/a/b", 2); get("/a/b");
          createPath("/c/d", 1);   // parent "/c" does not exist -> false
          get("/c");               // -1
  Output: true, 1, true, 2, false, -1

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Store full paths as keys in a HashMap<String,Integer>. createPath would still need to verify the
parent exists, which means computing the substring up to the last '/' and checking the map; that
part is fine. The "brute" weakness is re-deriving and re-storing whole path strings repeatedly and
not modeling the natural tree structure, which makes prefix/children questions awkward. It works
but doesn't leverage the hierarchical (trie-like) nature of the file system.

--- OPTIMAL (how I'd explain it in an interview) ---
Model the filesystem as a trie keyed by path COMPONENTS (the parts between '/'), not by single
characters. Each node holds a value and a map from child-component-name to child node. To
createPath, split the path on '/', walk from the root to the parent (all but the last component):
if any intermediate component is missing the parent doesn't exist -> return false; if the final
component already exists -> return false; otherwise create it with the value. get walks the same
component path and returns the node's value or -1 if any step is missing. Each operation is
O(number of components) using HashMap children for arbitrary component names.
*/

import java.util.HashMap;
import java.util.Map;

class DesignFileSystem {

    // Hand-rolled trie node keyed by path COMPONENT names (not chars).
    static class TrieNode {
        Map<String, TrieNode> children = new HashMap<>(); // component -> child node
        int value = -1;                                   // value bound to this path (-1 = unset)
    }

    private final TrieNode root;

    public DesignFileSystem() {
        root = new TrieNode(); // represents "/"
    }

    public boolean createPath(String path, int value) {
        // Split on '/'. Leading '/' yields an empty first token which we skip.
        String[] parts = path.split("/");
        TrieNode cur = root;

        // Walk through every component EXCEPT the last (that is the parent chain).
        for (int i = 1; i < parts.length - 1; i++) {
            TrieNode next = cur.children.get(parts[i]);
            if (next == null) return false; // a parent component is missing
            cur = next;
        }

        String leaf = parts[parts.length - 1];
        if (cur.children.containsKey(leaf)) return false; // path already exists

        // Parent exists and leaf is new: create and bind the value.
        TrieNode node = new TrieNode();
        node.value = value;
        cur.children.put(leaf, node);
        return true;
    }

    public int get(String path) {
        String[] parts = path.split("/");
        TrieNode cur = root;
        for (int i = 1; i < parts.length; i++) {
            cur = cur.children.get(parts[i]);
            if (cur == null) return -1; // some component along the path is missing
        }
        return cur.value;
    }

    public static void main(String[] args) {
        DesignFileSystem fs = new DesignFileSystem();
        System.out.println(fs.createPath("/a", 1));      // true
        System.out.println(fs.get("/a"));                // 1
        System.out.println(fs.createPath("/a/b", 2));    // true
        System.out.println(fs.get("/a/b"));              // 2
        System.out.println(fs.createPath("/c/d", 1));    // false (parent "/c" missing)
        System.out.println(fs.get("/c"));                // -1
    }
}

/* COMPLEXITY: createPath/get O(K) where K = number of path components (HashMap lookups).
   Space O(total components stored). TIPS/GOTCHAS: split("/") leaves an empty token at index 0 due
   to the leading slash, so start the loop at i=1. createPath fails if EITHER the path exists OR the
   parent doesn't; the root "/" has no parent. */
