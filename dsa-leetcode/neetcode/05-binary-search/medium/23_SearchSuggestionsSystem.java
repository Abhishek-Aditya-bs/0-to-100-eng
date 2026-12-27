/*
Problem 23: Search Suggestions System  [Binary Search | Medium]
LeetCode: 1268 - https://leetcode.com/problems/search-suggestions-system/

--- PROBLEM STATEMENT ---
You are given an array of strings products and a string searchWord. Design a system that
suggests at most three product names from products after each character of searchWord is
typed. Suggested products should have a common prefix with the typed portion of
searchWord. If there are more than three matching products, return the three
lexicographically smallest. Return a list of lists of the suggested products after each
character of searchWord is typed.

Constraints:
  1 <= products.length <= 1000
  1 <= products[i].length, searchWord.length <= 1000
  products[i] and searchWord consist of lowercase English letters.

Example:
  Input: products = ["mobile","mouse","moneypot","monitor","mousepad"], searchWord = "mouse"
  Output: [["mobile","moneypot","monitor"],
           ["mobile","moneypot","monitor"],
           ["mouse","mousepad"],
           ["mouse","mousepad"],
           ["mouse","mousepad"]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each of the L prefixes of searchWord, scan all N products, keep those that start with
the prefix, sort the matches, and take the first three. That is roughly
O(L * N * (compare + sort)) and re-filters the whole list at every prefix length. It
works but redundantly re-examines all products each step and sorts repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort products lexicographically once. For each prefix, the matching products form a
contiguous block in the sorted array, so binary-search for the first index whose product
is >= the current prefix, then walk forward taking up to three entries that still start
with the prefix. Because the array is sorted, the first three matches found are already
the three lexicographically smallest. Sorting is O(N log N * len) and each prefix step is
O(log N) plus a constant scan of three.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class SearchSuggestionsSystem {

    List<List<String>> suggestedProducts(String[] products, String searchWord) {
        // Sort once so lexicographically smallest matches appear first and matches are contiguous.
        Arrays.sort(products);
        List<List<String>> result = new ArrayList<>();
        int start = 0; // matches can only narrow as the prefix grows, so reuse the lower bound

        for (int i = 0; i < searchWord.length(); i++) {
            String prefix = searchWord.substring(0, i + 1);

            // Binary search: first index from 'start' whose product is >= prefix.
            int lo = start, hi = products.length;
            while (lo < hi) {
                int mid = lo + (hi - lo) / 2;
                if (products[mid].compareTo(prefix) < 0) {
                    lo = mid + 1;   // product sorts before prefix -> go right
                } else {
                    hi = mid;       // candidate; keep searching left for the first one
                }
            }
            start = lo; // products before 'start' can never match this or longer prefixes

            // Collect up to 3 products that actually start with the prefix.
            List<String> top3 = new ArrayList<>();
            for (int j = start; j < products.length && top3.size() < 3; j++) {
                if (products[j].startsWith(prefix)) {
                    top3.add(products[j]);
                } else {
                    break; // sorted: once a product stops matching, none after it will either
                }
            }
            result.add(top3);
        }
        return result;
    }

    public static void main(String[] args) {
        SearchSuggestionsSystem s = new SearchSuggestionsSystem();
        String[] products = {"mobile", "mouse", "moneypot", "monitor", "mousepad"};
        System.out.println(s.suggestedProducts(products, "mouse"));
        // [[mobile, moneypot, monitor], [mobile, moneypot, monitor], [mouse, mousepad],
        //  [mouse, mousepad], [mouse, mousepad]]

        String[] products2 = {"havana"};
        System.out.println(s.suggestedProducts(products2, "havana"));
        // [[havana], [havana], [havana], [havana], [havana], [havana]]
    }
}

/* COMPLEXITY: Time O(N log N * M + L log N) where M is avg word length, L is searchWord length;
   Space O(L * 3) for output. TIPS/GOTCHAS: Reusing 'start' across prefixes is a nice optimization;
   the break inside the scan relies on the array being sorted. */
