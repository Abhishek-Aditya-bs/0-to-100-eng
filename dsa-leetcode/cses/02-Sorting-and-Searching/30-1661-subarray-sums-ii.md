# 30. Subarray Sums II

> **CSES 1661** · [Task page](https://cses.fi/problemset/task/1661)
> **Difficulty** ★★★☆☆ · **Pattern** Prefix sum + hash map counting
> **LeetCode cousin** Subarray Sum Equals K (LC 560) — the same
> problem, same constraints, same trap
> **Harness** FastIO required

---

## 1. The problem

You are given an array of `n` integers, **which may be negative**.
Count how many contiguous subarrays sum to exactly `x`.

**Input.** First line: `n` and `x`. Second line: `a₁ … aₙ`.

**Output.** One integer — the number of such subarrays.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x`, `aᵢ` | `−10⁹ ≤ x, aᵢ ≤ 10⁹` — **negatives allowed** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 7
2 -1 3 5 -2

Output
2
```

The two windows are `[-1, 3, 5]` and the whole array
`2 − 1 + 3 + 5 − 2 = 7`. Nothing else reaches `7`.

---

## 2. What is really being asked

**One constraint changed and the algorithm must change with it.**
Problem 29 was this sentence with `1 ≤ aᵢ`, and its window was legal
only because widening always grew the sum. One `−1` kills that:
widening can now *shrink* the sum, so "too big, therefore shrink from
the left" stops being sound. Porting the window here is a **wrong
answer**, not a slow one.

**Reframe as prefix sums and the problem stops being about
subarrays.** Let `P₀ = 0` and `Pⱼ = a₁ + … + aⱼ`. Then the sum of the
window `a[i+1 … j]` is exactly `Pⱼ − Pᵢ`. So:

```
count subarrays with sum x
  ⇔ count index pairs i < j with  Pⱼ − Pᵢ = x
  ⇔ count pairs with  Pᵢ = Pⱼ − x
```

**Read it as:** every subarray is the difference of two prefix sums,
so counting subarrays is counting pairs of prefix values a fixed
distance apart.

- `Pⱼ` — the sum of the first `j` elements; `P₀ = 0` is the empty
  prefix and it must be in the table or windows starting at index 1
  are never counted

**Now it is a lookup problem, and lookup means a hash map.** Sweep
left to right. At each `j` you already hold a multiset of every
earlier prefix value — ask it "how many of you equal `Pⱼ − x`?" and
add that to the answer. One `O(1)` question per element.

---

## 3. Brute force

**Said out loud.** "Build the prefix array, then for every pair
`i < j` check whether `Pⱼ − Pᵢ = x`." Correct, obviously so, and it is
the sentence the optimal solution is derived *from* — do not skip it.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ pair checks
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** twenty billion comparisons need about two hundred
seconds, two hundred times the budget.

- `n²/2` — the number of unordered index pairs, `n(n−1)/2` rounded

**The tempting wrong fix.** Sort the prefixes and two-pointer for
pairs differing by `x`. `O(n log n)` and **wrong**: sorting discards
the `i < j` ordering, and `Pⱼ − Pᵢ = x` is not symmetric, so you count
pairs in the wrong direction. The left-to-right sweep keeps that
ordering for free.

---

## 4. Optimal approach

Sweep once. Before inserting `Pⱼ`, query the map for `Pⱼ − x`; the
map holds precisely `P₀ … Pⱼ₋₁`, so every hit is a genuine `i < j`.

```
 a  =     2   -1    3    5   -2        x = 7

 j  =  0   1    2    3    4    5
 P  =  0   2    1    4    9    7
        ▲                  ▲
        │                  └─ query 9-7=2 → seen once → +1
        │                     window a[2..4] = -1+3+5
        └─────────────────────────────────┐
                                          ▲
                              query 7-7=0 → seen once → +1
                                 window a[1..5] = 7

 map after each step (value → count)
   {0:1} {0:1,2:1} {..,1:1} {..,4:1} {..,9:1} {..,7:1}
                                        answer = 2
```

**The steps.**

1. `map = {0 → 1}` — the empty prefix, seen once.
2. `sum = 0`, `count = 0`.
3. For each `aᵢ`: `sum += aᵢ`.
4. `count += map.getOrDefault(sum − x, 0)`. **Query before insert.**
5. `map.merge(sum, 1, Integer::sum)`.
6. Print `count`.

**Invariant.** When the query at index `j` runs, the map contains one
entry per prefix `P₀ … Pⱼ₋₁` with its multiplicity — never `Pⱼ`
itself. That single ordering rule is what makes the count exact: it
forbids `i = j` (the empty window) and it forbids `i > j`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long x = io.nextLong();

        // prefix value -> how many times it has been seen
        HashMap<Long, Integer> seen = new HashMap<>(1 << 19);
        seen.put(0L, 1);          // the empty prefix P0 = 0

        long sum = 0;
        long count = 0;           // up to n(n+1)/2 = 2e10: long
        for (int i = 0; i < n; i++) {
            sum += io.nextInt();
            Integer c = seen.get(sum - x);   // query BEFORE insert
            if (c != null) count += c;
            seen.merge(sum, 1, Integer::sum);
        }

        io.println(count);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All pairs of prefixes | `O(n²)` | `O(n)` | TLE (~200 s) |
| Sort prefixes + pointer | `O(n log n)` | `O(n)` | **Wrong answer** |
| Two-pointer window | `O(n)` | `O(1)` | **Wrong answer** |
| **Prefix + hash map** | `O(n)` avg | `O(n)` | **Accepted** |

---

## 7. Gotchas

- **`count` must be `long`.** The array `0 0 … 0` with `x = 0` has
  `n(n+1)/2 = 2·10¹⁰` valid subarrays — ten times past
  `Integer.MAX_VALUE`. Toolkit trap 3, and the test that catches it is
  in the CSES set.
- **`sum` and the map key must be `long` too.** Prefixes range over
  `±2·10¹⁴`. An `int` key silently aliases distinct prefixes together
  and you get a plausible-looking wrong number.
- **Query before insert.** Reversing the two lines only breaks on
  `x = 0`, so the sample will not save you. Say the rule out loud when
  you write it: "the map holds the past, never the present."
- **Do not reuse the problem-29 window.** It is not merely slower
  here, it is incorrect — the running sum is no longer monotone in the
  window width.
- **`HashMap<Long,Integer>` boxes every key.** That is toolkit trap 6,
  and it is tolerable at `n = 2·10⁵` (about `10⁷` boxed operations)
  but not free. Pre-sizing the map, as above, avoids a dozen rehashes.
  If you ever meet an anti-hash test, mix the key
  (`h ^= h >>> 32` style) or hand-roll open addressing on a `long[]`.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can name the *reason*
  the window from the easier version stops working. "Widening no
  longer increases the sum" is the whole answer, and it is the
  difference between a candidate who memorised two templates and one
  who knows when each applies.
- **The derivation they want to hear.** Subarray sum → difference of
  two prefix sums → count pairs at a fixed distance → hash map. Four
  steps, each a single sentence. Rehearse it; it is reusable across
  half a dozen problems.
- **The follow-up they ask next.** "Sums divisible by `k`" — same
  sweep, key on `sum mod k` (CSES 1662, next in this folder, and LC
  974). Or "longest subarray summing to `x`" — store each prefix's
  *first* index instead of a count (LC 325).
- **Where the pattern transfers.** LC 560, 974, 523, 930, and 1074
  (2-D: fix a row pair, run this sweep on the column sums).
  Prefix-plus-map is the highest-yield trick in this whole folder.
