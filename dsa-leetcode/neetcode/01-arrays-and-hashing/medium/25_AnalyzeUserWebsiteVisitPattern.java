/*
Problem 25: Analyze User Website Visit Pattern  [Arrays & Hashing | Medium]
LeetCode: 1152 - https://leetcode.com/problems/analyze-user-website-visit-pattern/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given two string arrays `username` and `website` and an integer array
`timestamp`, all of the same length. The tuple [username[i], website[i],
timestamp[i]] means user username[i] visited website[i] at time timestamp[i].
A "pattern" is a list of three websites (not necessarily distinct), e.g.
["home","away","love"]. The score of a pattern is the number of users that
visited all three websites in that exact order (not necessarily contiguously; a
user only needs to have visited them in increasing-timestamp order). Return the
pattern with the largest score; if multiple tie, return the lexicographically
smallest one.

Constraints:
- 3 <= n == username.length == timestamp.length == website.length <= 50
- 1 <= username[i].length, website[i].length <= 10, lowercase letters only
- 0 <= timestamp[i] <= 10^9; no user visits two websites at the same time
- It is guaranteed at least one user visited at least 3 websites

Example:
  username  = ["joe","joe","joe","james","james","james","james","mary","mary","mary"]
  timestamp = [1,2,3,4,5,6,7,8,9,10]
  website   = ["home","about","career","home","cart","maps","home","home","about","career"]
  Output: ["home","about","career"]  (visited in order by both joe and mary -> score 2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The "brute" approach IS essentially the intended one given n <= 50. Group visits
by user, sort each user's visits by timestamp, enumerate all 3-website
subsequences (combinations of indices i<j<k) per user, and tally each distinct
ordered triple in a global map. The number of triples per user is C(visits,3),
which is tiny here, so the cubic blow-up is acceptable. Without the small-n
constraint this would be expensive.

--- OPTIMAL (how I'd explain it in an interview) ---
There is no asymptotically cheaper exact algorithm for arbitrary patterns; the
key correctness points are: (1) sort each user's visits by timestamp so order is
chronological, (2) use a Set per user when counting a triple so a single user
only contributes 1 to each distinct pattern even if they could form it multiple
ways, and (3) track the best pattern by max count, breaking ties with
lexicographic string comparison. Sorting tuples once up front keeps the per-user
combinations in correct order automatically.
*/

import java.util.*;

class AnalyzeUserWebsiteVisitPattern {
    public List<String> mostVisitedPattern(String[] username, long[] timestamp, String[] website) {
        int n = username.length;
        // Build visit records so we can sort globally by timestamp.
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> Long.compare(timestamp[a], timestamp[b]));

        // Group each user's websites in chronological order.
        Map<String, List<String>> userSites = new LinkedHashMap<>();
        for (int i : idx) {
            userSites.computeIfAbsent(username[i], k -> new ArrayList<>()).add(website[i]);
        }

        // Count, for each ordered triple (pattern), how many DISTINCT users formed it.
        Map<String, Integer> patternCount = new HashMap<>();
        String best = null;
        int bestCount = 0;
        for (List<String> sites : userSites.values()) {
            int m = sites.size();
            if (m < 3) continue;                 // need at least 3 visits to form a pattern
            Set<String> seen = new HashSet<>();  // per-user dedupe of triples
            for (int i = 0; i < m; i++)
                for (int j = i + 1; j < m; j++)
                    for (int k = j + 1; k < m; k++) {
                        // delimiter '#' is safe: websites are lowercase letters only
                        String pat = sites.get(i) + "#" + sites.get(j) + "#" + sites.get(k);
                        if (seen.add(pat)) {     // count this user only once per pattern
                            int c = patternCount.merge(pat, 1, Integer::sum);
                            // Track best: higher count wins; tie -> lexicographically smaller string.
                            if (best == null || c > bestCount || (c == bestCount && pat.compareTo(best) < 0)) {
                                best = pat;
                                bestCount = c;
                            }
                        }
                    }
        }
        return Arrays.asList(best.split("#"));
    }

    public static void main(String[] args) {
        AnalyzeUserWebsiteVisitPattern sol = new AnalyzeUserWebsiteVisitPattern();
        String[] users = {"joe","joe","joe","james","james","james","james","mary","mary","mary"};
        long[] ts      = {1,2,3,4,5,6,7,8,9,10};
        String[] sites = {"home","about","career","home","cart","maps","home","home","about","career"};
        System.out.println(sol.mostVisitedPattern(users, ts, sites)); // [home, about, career]
    }
}

/* COMPLEXITY: Time O(n log n + U * V^3) where U=users, V=max visits/user (tiny since n<=50), Space O(n + patterns).
   TIPS/GOTCHAS: Dedupe triples per user with a Set. Tie-break by lexicographic order. Sort by timestamp first. */
