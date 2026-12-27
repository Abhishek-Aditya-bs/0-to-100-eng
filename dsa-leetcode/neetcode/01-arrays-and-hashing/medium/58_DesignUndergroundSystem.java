/*
Problem 58: Design Underground System  [Arrays & Hashing | Medium]
LeetCode: 1396 - https://leetcode.com/problems/design-underground-system/

--- PROBLEM STATEMENT ---
Implement an UndergroundSystem class that tracks customer travel times between
stations and computes average travel time between station pairs:
  - checkIn(int id, String stationName, int t): a customer with the given id
    checks in at stationName at time t. A customer can only be checked in once
    at a time.
  - checkOut(int id, String stationName, int t): the customer checks out at
    stationName at time t.
  - getAverageTime(String startStation, String endStation): returns the average
    time it takes to travel from startStation to endStation directly (over all
    customers who completed exactly that startStation -> endStation trip). The
    direction matters; A->B may differ from B->A. It is guaranteed at least one
    such trip exists when this is queried.

Constraints:
  1 <= id, t <= 10^6; station names length 10, lowercase/uppercase letters & digits.
  At most 2 * 10^4 calls total; answers within 1e-5 of the actual value accepted.

Example:
  us.checkIn(45, "Leyton", 3);
  us.checkOut(45, "Waterloo", 15);            // trip Leyton->Waterloo took 12
  us.getAverageTime("Leyton", "Waterloo");    // 12.0

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive design would store every individual completed trip in a list and, on
each getAverageTime query, scan all trips matching the start/end pair to sum and
divide. That makes queries O(number of trips) and storage grow without bound,
which is wasteful when many queries hit the same route. We can do better by
aggregating as trips complete.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two hash maps. The first maps an active customer id -> (checkInStation,
checkInTime); checkIn writes it, checkOut reads and removes it. On checkOut,
form the route key "start->end" and update a second map route -> (totalTime,
tripCount), accumulating the elapsed time and incrementing the count. Then
getAverageTime is O(1): look up the route and return totalTime / tripCount.
All operations are O(1) average time.
*/

import java.util.HashMap;
import java.util.Map;

class DesignUndergroundSystem {

    // Helper holding a customer's active check-in.
    private static class CheckIn {
        String station;
        int time;
        CheckIn(String station, int time) { this.station = station; this.time = time; }
    }

    // Helper holding aggregate stats for a route.
    private static class Stat {
        double totalTime = 0; // sum of all trip durations on this route
        int count = 0;        // number of completed trips
    }

    private final Map<Integer, CheckIn> checkIns = new HashMap<>(); // id -> active check-in
    private final Map<String, Stat> routes = new HashMap<>();       // "start->end" -> stats

    public DesignUndergroundSystem() { }

    public void checkIn(int id, String stationName, int t) {
        // Record where/when this customer started; overwrites any stale entry.
        checkIns.put(id, new CheckIn(stationName, t));
    }

    public void checkOut(int id, String stationName, int t) {
        CheckIn in = checkIns.remove(id);           // pull and clear the active check-in
        String key = in.station + "->" + stationName;
        Stat s = routes.computeIfAbsent(key, k -> new Stat());
        s.totalTime += (t - in.time);               // accumulate elapsed time
        s.count++;                                   // one more completed trip
    }

    public double getAverageTime(String startStation, String endStation) {
        Stat s = routes.get(startStation + "->" + endStation);
        return s.totalTime / s.count;               // O(1) average lookup
    }

    public static void main(String[] args) {
        DesignUndergroundSystem us = new DesignUndergroundSystem();
        us.checkIn(45, "Leyton", 3);
        us.checkIn(32, "Paradise", 8);
        us.checkIn(27, "Leyton", 10);
        us.checkOut(45, "Waterloo", 15);   // Leyton->Waterloo: 12
        us.checkOut(27, "Waterloo", 20);   // Leyton->Waterloo: 10
        us.checkOut(32, "Cambridge", 22);  // Paradise->Cambridge: 14
        System.out.println(us.getAverageTime("Paradise", "Cambridge")); // 14.0
        System.out.println(us.getAverageTime("Leyton", "Waterloo"));    // 11.0
        us.checkIn(10, "Leyton", 24);
        us.checkOut(10, "Waterloo", 38);   // Leyton->Waterloo: 14
        System.out.println(us.getAverageTime("Leyton", "Waterloo"));    // 12.0
    }
}

/* COMPLEXITY: Time O(1) average per operation, Space O(passengers in transit + distinct routes).
   TIPS/GOTCHAS: Aggregate (sum,count) per route on checkOut instead of storing every trip; remember direction matters, so key the route as start->end. */
