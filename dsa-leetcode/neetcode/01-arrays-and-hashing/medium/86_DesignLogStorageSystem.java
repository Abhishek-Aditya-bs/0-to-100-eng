/*
Problem 86: Design Log Storage System  [Arrays & Hashing | Medium]
LeetCode: 635 - https://leetcode.com/problems/design-log-storage-system/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You have several logs, each with a unique integer id and a timestamp string in the format
"Year:Month:Day:Hour:Minute:Second" (e.g. "2017:01:01:23:59:59"), all components zero-padded.
  - void put(int id, String timestamp): store a log.
  - int[] retrieve(String start, String end, String granularity): return the ids of all logs whose
    timestamp falls within [start, end] INCLUSIVE, comparing only up to the given granularity level.
    Granularity is one of: "Year","Month","Day","Hour","Minute","Second".
Constraints: 1 <= id <= 500; ~500 calls to put/retrieve; timestamps in the year range 2000..2017.

Worked example:
  put(1, "2017:01:01:23:59:59")
  put(2, "2017:01:01:22:59:59")
  put(3, "2016:01:01:00:00:00")
  retrieve("2016:01:01:01:01:01","2017:01:01:23:00:00","Year")  -> [1,2,3]   (everything in 2016..2017)
  retrieve("2016:01:01:01:01:01","2017:01:01:23:00:00","Hour")  -> [1,2]     (log 3 falls outside the hour range)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Store each (id, timestamp) pair in a list. On retrieve, for every stored log, split both the log's
timestamp and the start/end bounds on ':' into their six numeric fields, then compare field-by-field
only up to the index implied by the granularity. Collect ids that lie within bounds. This works but
involves repeated string splitting and multi-field numeric comparison on every query.

--- OPTIMAL (how I'd explain it in an interview) ---
Crucial insight: because every field is fixed-width and zero-padded and the components run from coarse
to fine (Year:Month:...:Second), plain lexicographic STRING comparison respects chronological order.
So map each granularity to a prefix length (Year->4, Month->7, Day->10, Hour->13, Minute->16, Second->19)
and TRUNCATE start, end, and each stored timestamp to that prefix. A log qualifies iff its truncated
prefix is >= truncated start and <= truncated end (string compareTo). put is O(1); retrieve is O(n)
over stored logs (or O(log n) with a sorted structure + binary search on the truncated key).
*/

import java.util.*;

class DesignLogStorageSystem {

    static class LogSystem {
        private final List<Object[]> logs = new ArrayList<>(); // each entry: {Integer id, String timestamp}

        // Maps granularity -> number of characters to keep when truncating "YYYY:MM:DD:HH:MM:SS".
        private final Map<String, Integer> gran = new HashMap<>();

        public LogSystem() {
            gran.put("Year", 4);    // "2017"
            gran.put("Month", 7);   // "2017:01"
            gran.put("Day", 10);    // "2017:01:01"
            gran.put("Hour", 13);   // "2017:01:01:23"
            gran.put("Minute", 16); // "2017:01:01:23:59"
            gran.put("Second", 19); // "2017:01:01:23:59:59"
        }

        public void put(int id, String timestamp) {
            logs.add(new Object[]{id, timestamp}); // O(1) append
        }

        public List<Integer> retrieve(String start, String end, String granularity) {
            int len = gran.get(granularity);          // how many chars define this granularity
            String s = start.substring(0, len);       // truncated lower bound
            String e = end.substring(0, len);         // truncated upper bound

            List<Integer> result = new ArrayList<>();
            for (Object[] log : logs) {
                int id = (int) log[0];
                String ts = ((String) log[1]).substring(0, len); // truncate the log too
                // Zero-padded fixed-width fields => lexicographic compare == chronological compare.
                if (ts.compareTo(s) >= 0 && ts.compareTo(e) <= 0) {
                    result.add(id);
                }
            }
            return result;
        }
    }

    public static void main(String[] args) {
        LogSystem ls = new LogSystem();
        ls.put(1, "2017:01:01:23:59:59");
        ls.put(2, "2017:01:01:22:59:59");
        ls.put(3, "2016:01:01:00:00:00");

        System.out.println(ls.retrieve("2016:01:01:01:01:01", "2017:01:01:23:00:00", "Year"));
        // [1, 2, 3]
        System.out.println(ls.retrieve("2016:01:01:01:01:01", "2017:01:01:23:00:00", "Hour"));
        // [1, 2]
    }
}

/* COMPLEXITY: Time O(1) put, O(n) retrieve (n = stored logs); Space O(n). With a TreeMap keyed on full
   timestamps you can get O(log n + k) retrieve. TIPS/GOTCHAS: The trick is zero-padded coarse-to-fine fields
   make string compareTo == time order, so just truncate to the granularity prefix length and compare strings.
   The range is inclusive on BOTH ends (use >= and <=). */
