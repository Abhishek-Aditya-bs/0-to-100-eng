/*
Problem 02: Naming a Company  [Arrays & Hashing | Hard]
LeetCode: 2306 - https://leetcode.com/problems/naming-a-company/

--- PROBLEM STATEMENT ---
You are given an array of unique strings ideas. The naming process:
  1. Pick 2 distinct names ideaA and ideaB.
  2. Swap their FIRST letters.
  3. If BOTH new names are NOT present in the original ideas, then "ideaA ideaB"
     (concatenated with a space) is a valid company name; otherwise invalid.
Return the number of distinct valid company names. Note order matters: (A,B) and
(B,A) produce different names, so both directions are counted.
Constraints: 2 <= ideas.length <= 5*10^4; 1 <= ideas[i].length <= 10;
             lowercase letters; all strings unique.

Example:
  Input:  ideas = ["coffee","donuts","time","toffee"]
  Output: 6
  (valid: doffee conuts, conuts doffee, tonuts dime, tonuts doffee, dime tonuts, doffee tonuts)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every ordered pair of distinct ideas, swap their first letters, and check via a
HashSet whether either swapped name already exists. Count the pairs where neither
exists. With n up to 5*10^4 this is O(n^2) pairs and each check is O(L) for string
work, giving ~2.5*10^9 operations which is far too slow and will time out.

--- OPTIMAL (how I'd explain it in an interview) ---
Group every idea by its first letter into 26 buckets, where each bucket stores the
SUFFIX (the word minus its first letter) in a set. For two first letters a and b, a
pair (word from a, word from b) is VALID only when swapping first letters does NOT
collide with an existing word: i.e. the suffix is unique to its own group and not
shared. So for each pair of groups (a,b), the count of suffixes present ONLY in a
(call it x) and ONLY in b (y) gives x*y valid names for that direction. Iterate all
26*26 letter pairs; for each, compute the size of the intersection of suffix sets,
then x = sizeA - common, y = sizeB - common, and add 2*x*y (both orderings).
This is O(26^2 * n) ≈ linear in input.
*/

import java.util.HashSet;
import java.util.Set;

class NamingACompany {

    public long distinctNames(String[] ideas) {
        // suffixes[c] = set of strings that are ideas starting with letter ('a'+c),
        // with their first character removed.
        @SuppressWarnings("unchecked")
        Set<String>[] suffixes = new HashSet[26];
        for (int i = 0; i < 26; i++) suffixes[i] = new HashSet<>();

        for (String idea : ideas) {
            int first = idea.charAt(0) - 'a';
            suffixes[first].add(idea.substring(1)); // store suffix only
        }

        long count = 0;
        // Consider each unordered pair of first letters (i, j).
        for (int i = 0; i < 26; i++) {
            for (int j = i + 1; j < 26; j++) {
                // Count suffixes shared by both groups. A shared suffix means the
                // swap would re-create an existing word -> those pairings are invalid.
                int common = 0;
                for (String s : suffixes[i]) {
                    if (suffixes[j].contains(s)) common++;
                }
                // Suffixes unique to group i and group j respectively.
                long onlyI = suffixes[i].size() - common;
                long onlyJ = suffixes[j].size() - common;
                // Each unique-i with each unique-j gives a valid name; *2 for both orders.
                count += 2 * onlyI * onlyJ;
            }
        }
        return count;
    }

    public static void main(String[] args) {
        NamingACompany s = new NamingACompany();
        System.out.println("Test 1: " + s.distinctNames(
                new String[]{"coffee", "donuts", "time", "toffee"})); // 6
        System.out.println("Test 2: " + s.distinctNames(
                new String[]{"lack", "back"}));                       // 0
    }
}

/* COMPLEXITY: Time O(26^2 * n) over all suffix comparisons, Space O(n) for the buckets.
   TIPS/GOTCHAS: Group by first letter and reason over SUFFIXES, not full strings. A shared
   suffix between two groups kills both pairings (the swap reproduces an existing word).
   Multiply by 2 because (A,B) and (B,A) are distinct names. Use long to avoid overflow. */
