/*
Problem 03: Remove Sub-Folders from the Filesystem  [Tries | Medium]
LeetCode: 1233 - https://leetcode.com/problems/remove-sub-folders-from-the-filesystem/

--- PROBLEM STATEMENT ---
Given a list of folders, folder[i] is the absolute path to the i-th folder, remove all
sub-folders and return the folders in any order. Folder "/a/b" is a sub-folder of "/a" because
"/a" is a prefix of it followed by a '/'. The format of a path is one or more '/' separated
segments, each a lowercase English letter sequence; every path starts with '/' and does not end
with '/'.

Constraints:
  - 1 <= folder.length <= 4 * 10^4
  - 2 <= folder[i].length <= 100
  - folder[i] contains only lowercase letters and '/'.
  - folder[i] always starts with '/', never ends with '/'.
  - Each folder name is unique.

Worked example:
  Input:  folder = ["/a","/a/b","/c/d","/c/d/e","/c/f"]
  Output: ["/a","/c/d","/c/f"]
  Explanation: "/a/b" is under "/a"; "/c/d/e" is under "/c/d"; both are removed.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every folder check against every other folder whether one is a proper prefix-path of the
other (other.startsWith(folder + "/")). Keep only folders that are not a sub-folder of anyone.
That is O(N^2 * L) comparisons. With N up to 4*10^4 this is ~1.6*10^9 string comparisons, far
too slow and it repeats work across overlapping prefixes.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the folders lexicographically. After sorting, any sub-folder appears immediately after its
parent and shares the parent as a path-prefix. Keep a "last kept" folder; for each next folder,
it is a sub-folder iff it starts with lastKept + "/". If so, skip it; otherwise keep it and make
it the new lastKept. This is O(N log N) for the sort plus O(N * L) for the scan. (A trie of path
segments also works in O(total chars): insert each split path and mark ancestors, but the
sort-and-scan is simpler and matches the prefix-tree intuition of this category.)
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class RemoveSubFoldersFromTheFilesystem {

    public List<String> removeSubfolders(String[] folder) {
        // Sort so parents precede their sub-folders lexicographically.
        Arrays.sort(folder);

        List<String> result = new ArrayList<>();
        String lastKept = null; // the most recent top-level folder we retained

        for (String f : folder) {
            // f is a sub-folder of lastKept iff it begins with "lastKept/".
            // The trailing '/' check avoids treating "/ab" as a child of "/a".
            if (lastKept == null || !f.startsWith(lastKept + "/")) {
                result.add(f);   // not contained in any kept folder -> keep it
                lastKept = f;    // it becomes the new boundary
            }
            // else: f sits under lastKept, so it is a sub-folder -> drop it.
        }
        return result;
    }

    public static void main(String[] args) {
        RemoveSubFoldersFromTheFilesystem s = new RemoveSubFoldersFromTheFilesystem();

        String[] in1 = {"/a", "/a/b", "/c/d", "/c/d/e", "/c/f"};
        System.out.println(s.removeSubfolders(in1)); // [/a, /c/d, /c/f]

        String[] in2 = {"/a", "/a/b/c", "/a/b/d"};
        System.out.println(s.removeSubfolders(in2)); // [/a]
    }
}

/* COMPLEXITY: Time O(N log N + N*L) (sort dominates), Space O(N) for output (O(log N) sort aux).
   TIPS/GOTCHAS: must append '/' when prefix-testing, else "/abc" wrongly looks like a child of
   "/ab". Sorting is what guarantees a parent precedes all of its descendants. */
