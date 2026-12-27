/*
Problem 09: Simplify Path  [Stack | Medium]
LeetCode: 71 - https://leetcode.com/problems/simplify-path/

--- PROBLEM STATEMENT ---
Given an absolute Unix-style path `path`, return the simplified canonical path. Rules:
- A path always begins with a single slash '/'.
- A single period '.' refers to the current directory (no-op).
- A double period '..' refers to moving up one directory level.
- Multiple consecutive slashes are treated as a single slash '/'.
The canonical path must start with '/', join directory names with a single '/', have no
trailing '/' (unless it is the root '/'), and contain no '.' or '..' components.

Constraints: 1 <= path.length <= 3000; path consists of English letters, digits, '.',
'/', '_'; path is a valid absolute Unix path.

Example:
  Input:  path = "/a/./b/../../c/"
  Output: "/c"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to repeatedly find a "/dir/.." substring and string-replace it with "",
also stripping "/." and collapsing "//", looping until the string stops changing. Each
pass is O(n) and you might need O(n) passes, giving O(n^2) with lots of fragile regex/
string surgery. It works but is slow and easy to get wrong on edge cases like "/../".

--- OPTIMAL (how I'd explain it in an interview) ---
Split the path on '/'. A stack naturally models directory navigation: scan each token,
skip empty tokens and '.', pop on '..' (only if the stack is non-empty), and push any
real directory name. At the end, join the stack contents with '/' and prepend '/'. This
is a single O(n) pass; the stack is exactly the surviving directory hierarchy.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class SimplifyPath {
    public String simplifyPath(String path) {
        Deque<String> stack = new ArrayDeque<>(); // holds surviving directory names
        // Split on '/'; consecutive slashes produce empty strings which we skip.
        for (String part : path.split("/")) {
            if (part.isEmpty() || part.equals(".")) {
                continue;                       // "" (//) and "." are no-ops
            } else if (part.equals("..")) {
                if (!stack.isEmpty()) stack.pop(); // go up one level if possible
            } else {
                stack.push(part);               // a real directory name
            }
        }
        // Build the canonical path. Stack is LIFO, so iterate in reverse insertion order.
        StringBuilder sb = new StringBuilder();
        // descendingIterator gives oldest-pushed first (correct root-to-leaf order).
        var it = stack.descendingIterator();
        while (it.hasNext()) {
            sb.append('/').append(it.next());
        }
        return sb.length() == 0 ? "/" : sb.toString(); // root if empty
    }

    public static void main(String[] args) {
        SimplifyPath sol = new SimplifyPath();
        System.out.println(sol.simplifyPath("/a/./b/../../c/")); // /c
        System.out.println(sol.simplifyPath("/../"));            // /
        System.out.println(sol.simplifyPath("/home//foo/"));     // /home/foo
    }
}

/* COMPLEXITY: Time O(n) to split and scan, Space O(n) for the stack/output.
   TIPS/GOTCHAS: Skip empty tokens (from "//") and "."; only pop on ".." when stack is non-empty;
   remember to return "/" for the root case, not an empty string. */
