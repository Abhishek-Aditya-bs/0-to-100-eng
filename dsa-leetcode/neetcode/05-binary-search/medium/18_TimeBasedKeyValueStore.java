/*
Problem 18: Time Based Key Value Store  [Binary Search | Medium]
LeetCode: 981 - https://leetcode.com/problems/time-based-key-value-store/

--- PROBLEM STATEMENT ---
Design a time-based key-value data structure that can store multiple values for the same key at
different timestamps and retrieve the key's value at a certain timestamp. Implement TimeMap:
  - TimeMap()                          initializes the object.
  - void set(String key, String value, int timestamp)  stores key -> value at the given timestamp.
  - String get(String key, int timestamp)  returns a value such that set was previously called
    with timestamp_prev <= timestamp. If multiple, return the one with the LARGEST timestamp_prev.
    If none exists, return "".
It is guaranteed that all set timestamps for a given key are strictly increasing.
Constraints: 1 <= key/value length <= 100, 1 <= timestamp <= 1e7, up to 2*1e5 calls.

Example:
  set("foo","bar",1); get("foo",1) -> "bar"; get("foo",3) -> "bar" (latest <= 3 is ts 1);
  set("foo","bar2",4); get("foo",4) -> "bar2"; get("foo",5) -> "bar2".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea for get is to store each key's (timestamp, value) entries in a list and, on a query,
scan the whole list to find the entry with the largest timestamp <= the query. set is O(1) but each
get becomes O(m) where m is the number of versions for that key, which is slow when a hot key has
many versions and gets queried often.

--- OPTIMAL (how I'd explain it in an interview) ---
Because set timestamps for a key arrive in strictly increasing order, each key's list of timestamps
is already sorted. So store, per key, parallel lists (or a list of pairs) of timestamps and values.
On get, binary search the timestamps list for the rightmost entry with timestamp <= query (a
"floor"/upper-bound style search). set is O(1) amortized (append); get is O(log m). This is the
classic binary-search-on-sorted-history pattern.
*/

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class TimeBasedKeyValueStore {

    // Inner store class IS the required API
    static class TimeMap {
        // key -> list of [timestamp, value] kept in ascending timestamp order
        private final Map<String, List<int[]>> times;   // timestamps per key
        private final Map<String, List<String>> values; // values per key (parallel index)

        public TimeMap() {
            times = new HashMap<>();
            values = new HashMap<>();
        }

        public void set(String key, String value, int timestamp) {
            // timestamps arrive strictly increasing, so appending keeps the list sorted
            times.computeIfAbsent(key, k -> new ArrayList<>()).add(new int[]{timestamp});
            values.computeIfAbsent(key, k -> new ArrayList<>()).add(value);
        }

        public String get(String key, int timestamp) {
            List<int[]> ts = times.get(key);
            if (ts == null) return "";              // key never set
            int lo = 0, hi = ts.size() - 1, ans = -1;
            while (lo <= hi) {                      // find rightmost ts <= timestamp
                int mid = lo + (hi - lo) / 2;
                if (ts.get(mid)[0] <= timestamp) {
                    ans = mid;                      // candidate; look further right for a bigger ts
                    lo = mid + 1;
                } else {
                    hi = mid - 1;                   // too large, go left
                }
            }
            return ans == -1 ? "" : values.get(key).get(ans);
        }
    }

    public static void main(String[] args) {
        TimeMap tm = new TimeMap();
        tm.set("foo", "bar", 1);
        System.out.println(tm.get("foo", 1)); // bar
        System.out.println(tm.get("foo", 3)); // bar
        tm.set("foo", "bar2", 4);
        System.out.println(tm.get("foo", 4)); // bar2
        System.out.println(tm.get("foo", 5)); // bar2
        System.out.println(tm.get("foo", 0)); // "" (no entry <= 0)
    }
}

/* COMPLEXITY: set O(1) amortized, get O(log m) per key's history; Space O(total entries).
   TIPS/GOTCHAS: Rely on the guarantee that timestamps are strictly increasing so appends stay
   sorted. The get search is a "floor" — track the last index where ts <= query, return "" if none. */
