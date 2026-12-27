/*
Problem 19: IP to CIDR  [Bit Manipulation | Medium]
LeetCode: 751 - https://leetcode.com/problems/ip-to-cidr/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
A CIDR block "A.B.C.D/k" denotes all IPv4 addresses whose first k bits match the base IP.
Given a starting IPv4 address string ip and an integer n, cover exactly the n consecutive
addresses [ip, ip + n - 1] using as FEW CIDR blocks as possible, covering NO address outside the
range. Return the list of CIDR strings (in order).
Constraints: ip is a valid IPv4 ("a.b.c.d"); 1 <= n <= 1000; the range stays within IPv4 space.
Example: ip = "255.0.0.7", n = 10 ->
  ["255.0.0.7/32", "255.0.0.8/29", "255.0.0.16/32"]
  /32 covers the lone 255.0.0.7; /29 covers the aligned block of 8 (255.0.0.8..15); /32 the last.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Convert ip to a 32-bit integer and emit each of the n addresses as its own "/32" block. This is
trivially correct and covers exactly the range, but it ignores aggregation and produces up to n
blocks — the opposite of "as few as possible." Useful only as a sanity baseline.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy with bit alignment. Convert ip to a 32-bit unsigned integer `start`. At each step the
largest aligned block we may start at `start` is limited by two things: alignment, given by the
lowest set bit of start = (start & -start) (a block of size s requires start be a multiple of s),
and the remaining count n. Pick block size = the largest power of two that is <= both the
alignment value and n (alignment defaults to 2^32 when start==0). The prefix length is
32 - log2(size). Emit the CIDR, then advance start += size and n -= size, repeating until n==0.
Use long to hold the 32-bit value unsigned. Each block at least doubles progress in the common
case; the loop is short.
*/

import java.util.ArrayList;
import java.util.List;

class IPToCIDR {

    public List<String> ipToCIDR(String ip, int n) {
        long start = ipToLong(ip); // 32-bit value held in a long (unsigned-safe)
        List<String> result = new ArrayList<>();

        while (n > 0) {
            // Alignment: largest block size the current start can BEGIN (lowest set bit).
            // When start == 0, any alignment is fine -> cap at 2^32.
            long lowBit = start & (-start);
            long maxByAlign = (start == 0) ? (1L << 32) : lowBit;

            // Largest power of two <= remaining count n.
            long maxByCount = Long.highestOneBit(n);

            long size = Math.min(maxByAlign, maxByCount); // chosen block size (power of 2)

            // prefix length = 32 - log2(size).
            int prefix = 32 - Long.numberOfTrailingZeros(size);
            result.add(longToIp(start) + "/" + prefix);

            // Advance past this block.
            start += size;
            n -= size;
        }
        return result;
    }

    // "a.b.c.d" -> 32-bit integer value.
    private long ipToLong(String ip) {
        String[] parts = ip.split("\\.");
        long val = 0;
        for (String p : parts) {
            val = (val << 8) | Integer.parseInt(p);
        }
        return val;
    }

    // 32-bit integer value -> "a.b.c.d".
    private String longToIp(long val) {
        return ((val >> 24) & 0xFF) + "." +
               ((val >> 16) & 0xFF) + "." +
               ((val >> 8) & 0xFF) + "." +
               (val & 0xFF);
    }

    public static void main(String[] args) {
        IPToCIDR s = new IPToCIDR();
        System.out.println(s.ipToCIDR("255.0.0.7", 10));
        // expected [255.0.0.7/32, 255.0.0.8/29, 255.0.0.16/32]
        System.out.println(s.ipToCIDR("117.145.102.62", 8));
        // expected [117.145.102.62/31, 117.145.102.64/30, 117.145.102.68/31]
    }
}

/* COMPLEXITY: Time O(#blocks) (bounded, since each block is a maximal aligned power of two),
   Space O(#blocks) for output.
   TIPS/GOTCHAS: Block size is min(alignment = start&-start, highestOneBit(n)); prefix =
   32 - log2(size). Use long to avoid signed-int issues on the high bit of IPs like 255.x.x.x. */
