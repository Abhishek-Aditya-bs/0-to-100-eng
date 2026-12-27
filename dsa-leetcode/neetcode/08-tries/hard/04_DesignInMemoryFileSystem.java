/*
Problem 04: Design In-Memory File System  [Tries | Hard]
LeetCode: 588 - https://leetcode.com/problems/design-in-memory-file-system/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design an in-memory file system simulating these operations:

  - ls(String path):
      * If path is a FILE path, return a list containing just that file's name.
      * If path is a DIRECTORY path, return all file and directory names in that
        directory, sorted in lexicographic order.
  - mkdir(String path): create a directory; create all intermediate
      directories along the path that do not yet exist.
  - addContentToFile(String filePath, String content): if the file does not
      exist, create it (and any missing intermediate dirs); then APPEND content.
  - readContentFromFile(String filePath): return the file's full content.

Constraints:
  - Paths are absolute, start with '/', and do NOT end with '/' (except root "/").
  - Directory and file names contain only lowercase letters and digits.
  - 1 <= number of calls <= ~300; content lengths are small.

Example:
  FileSystem fs = new FileSystem();
  fs.ls("/")                            -> []
  fs.mkdir("/a/b/c")
  fs.addContentToFile("/a/b/c/d","hello")
  fs.ls("/")                            -> ["a"]
  fs.readContentFromFile("/a/b/c/d")    -> "hello"

--- BRUTE FORCE (approach only, NO code) ---
Store every full path string in a flat hash map (path -> content for files,
plus a set of directory paths). To list a directory you'd scan every stored key
and string-match those that are immediate children of the queried path. ls then
costs O(total entries * path length) per call and directory bookkeeping for
mkdir/intermediate creation gets awkward, since "is this a dir or file" and
parent relationships aren't structurally represented — only inferred by parsing
strings repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
Model the filesystem as a Trie where each EDGE is a path component (a directory
or file name) rather than a single character. Each node is either a directory
(a sorted/hashed map of name -> child node) or a file (holds a content string).
mkdir and addContentToFile both split the path on '/' and walk/create nodes
component by component. ls navigates to the target node: if it's a file return
its name; if a directory return its children's names sorted. Using a TreeMap for
children keeps names in lexicographic order for free, so ls is just reading the
keys. Every operation is O(path-components + children) — naturally hierarchical.
*/

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

class DesignInMemoryFileSystem {

    // --- Hand-built Trie node: each node is a dir OR a file ---
    static class TrieNode {
        boolean isFile = false;
        StringBuilder content = new StringBuilder();          // used only if isFile
        TreeMap<String, TrieNode> children = new TreeMap<>(); // name -> child (sorted)
    }

    // The class itself IS the designed API (FileSystem).
    private final TrieNode root = new TrieNode();

    public DesignInMemoryFileSystem() { }

    public List<String> ls(String path) {
        TrieNode node = navigate(path);
        List<String> res = new ArrayList<>();
        if (node.isFile) {
            // For a file path, ls returns just the file's own name (last component).
            res.add(lastComponent(path));
        } else {
            // For a directory, return child names; TreeMap already keeps them sorted.
            res.addAll(node.children.keySet());
        }
        return res;
    }

    public void mkdir(String path) {
        // Walk the path, creating any missing intermediate directory nodes.
        TrieNode node = root;
        for (String part : split(path)) {
            node = node.children.computeIfAbsent(part, k -> new TrieNode());
        }
    }

    public void addContentToFile(String filePath, String content) {
        TrieNode node = root;
        for (String part : split(filePath)) {
            node = node.children.computeIfAbsent(part, k -> new TrieNode());
        }
        node.isFile = true;     // the final node is a file
        node.content.append(content); // append (create-then-append semantics)
    }

    public String readContentFromFile(String filePath) {
        return navigate(filePath).content.toString();
    }

    // --- helpers ---

    // Navigate to the node addressed by an existing path (assumes it exists).
    private TrieNode navigate(String path) {
        TrieNode node = root;
        for (String part : split(path)) {
            node = node.children.get(part);
        }
        return node;
    }

    // Split an absolute path into its non-empty components.
    private String[] split(String path) {
        if (path.equals("/")) return new String[0];
        // leading slash produces an empty first token, so start splitting after it
        return path.substring(1).split("/");
    }

    private String lastComponent(String path) {
        String[] parts = split(path);
        return parts[parts.length - 1];
    }

    public static void main(String[] args) {
        DesignInMemoryFileSystem fs = new DesignInMemoryFileSystem();
        System.out.println(fs.ls("/"));                         // []
        fs.mkdir("/a/b/c");
        fs.addContentToFile("/a/b/c/d", "hello");
        System.out.println(fs.ls("/"));                         // [a]
        System.out.println(fs.readContentFromFile("/a/b/c/d")); // hello
        fs.addContentToFile("/a/b/c/d", "world");
        System.out.println(fs.readContentFromFile("/a/b/c/d")); // helloworld
        System.out.println(fs.ls("/a/b/c"));                    // [d]
        System.out.println(fs.ls("/a/b/c/d"));                  // [d]  (file path -> its name)
    }
}

/* COMPLEXITY: Time per op O(P + K log K) where P = path components and K = #
   children listed (TreeMap keeps order, so ls is just key iteration); Space O(N)
   over all created nodes/content. TIPS/GOTCHAS: ls on a FILE path returns the file
   name, not its content; use TreeMap so lexicographic ordering is automatic. */
