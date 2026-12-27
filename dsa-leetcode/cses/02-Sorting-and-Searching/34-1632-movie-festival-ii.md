# 34. Movie Festival II

> **CSES 1632** · [Task page](https://cses.fi/problemset/task/1632)
> **Difficulty** ★★★★☆ · **Pattern** Interval greedy + TreeMap best fit
> **LeetCode cousin** Meeting Rooms II (LC 253) is the sibling; this
> is the "maximise watched, `k` rooms" version, harder than any LC
> **Harness** FastIO required

---

## 1. The problem

A club of `k` members wants to watch as many movies as possible. Each
movie runs from `a` to `b`; a member must watch a movie **in full**
and cannot be in two places at once. Maximise the total number of
movies watched across all members.

**Input.** First line: `n` and `k`. Then `n` lines, each a start `a`
and an end `b`.

**Output.** One integer — the maximum total number of movies.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `k` | `1 ≤ k ≤ n ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a < b ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 2
1 5
8 10
3 6
2 5
6 9

Output
4
```

Member 1 watches `(1,5)` then `(6,9)`; member 2 watches `(2,5)` then
`(8,10)`. Only `(3,6)` is left out — four of five.

---

## 2. What is really being asked

**This is interval scheduling with `k` machines.** Each member runs
one interval at a time, and you want the largest set of intervals that
splits into `k` non-overlapping chains. At `k = 1` it is textbook
activity selection (CSES 1629); the `k` turns one state variable into
a small ordered collection — a **multiset**.

**And that state is tiny.** A member is fully described by one number:
when it becomes free. The whole schedule is `k` integers, and each
movie asks one question of them.

**Read it as:** sort the movies by end time, keep the members' free
times in an ordered multiset, and for each movie ask the multiset for
the largest free time that is still `≤ a`.

- free time — the end of the last movie that member watched, `0` if
  none
- "largest `≤ a`" — a `floorKey` query, which is why this is a
  `TreeMap` and not a heap

**Why a heap is not enough.** The single-member version needs only
"the earliest free member", which a min-heap gives. Here you want the
*latest* free member who still qualifies — best fit, not first fit —
and that is an ordered-predecessor query. `TreeMap.floorEntry` is
exactly it.

---

## 3. Brute force

**Said out loud.** "A set of movies is watchable by `k` members
exactly when no instant is covered by more than `k` of them. So try
every subset, largest first, and test that condition." Correct — it is
even a clean characterisation — and completely unusable.

**Cost.** Time `O(2ⁿ · n)`, space `O(n)`.

```
n = 2·10⁵  ⇒  2ⁿ subsets — a number with 60 000 digits
even n = 30  ⇒  2³⁰ · 30 ≈ 3·10¹⁰  ⇒  ~300 s  ⇒  TLE
```

**Read it as:** subset enumeration dies before `n = 35`, five orders
of magnitude short of the real input.

- `2ⁿ` — one bit per movie, taken or not

**The tempting middle ground.** "Run the single-member greedy `k`
times on the leftovers." `O(k·n) ≈ 4·10¹⁰` — still TLE, and far from
obviously correct. Go to the multiset.

---

## 4. Optimal approach

Sort by end time. Sweep. For each movie, ask the multiset for the
largest free time `≤ a`; if one exists, that member takes the movie
and their free time becomes `b`.

```
 sorted by end:  (1,5) (2,5) (3,6) (6,9) (8,10)     k = 2

 free times   movie    floor(a)   action     count
 ──────────────────────────────────────────────────
 {0, 0}       (1,5)    0          take  →    1   {0,5}
 {0, 5}       (2,5)    0          take  →    2   {5,5}
 {5, 5}       (3,6)    none       skip       2   {5,5}
 {5, 5}       (6,9)    5          take  →    3   {5,9}
 {5, 9}       (8,10)   5          take  →    4   {9,10}
                                       answer = 4
```

**The steps.**

1. Read the pairs, pack each as `(b << 31) | a` in a `long`, sort.
   A plain numeric sort on the packed value orders by end time.
2. `free = {0 → k}` — all `k` members idle from time `0`.
3. For each movie `(a, b)` in end order: `e = free.floorEntry(a)`.
4. If `e` is null, skip the movie — nobody is free in time.
5. Otherwise decrement the count at `e.getKey()` (removing the key if
   it hits zero), add one at `b`, and increment the answer.

**Invariant.** After processing the first `i` movies, `free` holds
exactly `k` values: the times at which the members become available
under a schedule that watches the greedy's count of those `i` movies,
and no schedule of those `i` movies watches more.

**Proof part one — why sort by end time.** Take any optimal schedule.
If some member watches movie `j` where the greedy would have given it
movie `i` with `end(i) ≤ end(j)`, swap `i` in for `j`. Everything the
optimum ran after `j` on that member started at `≥ end(j) ≥ end(i)`,
so it still fits. The count is unchanged, and the schedule is one step
closer to the greedy's. Repeat: an optimal schedule agreeing with the
greedy exists.

**Proof part two — why best fit, not first fit.** Say the greedy
gives movie `(a, b)` to the member with the largest free time `t ≤ a`
while the optimum gives it to one with free time `t′ ≤ t`. Swap the
two members' entire remaining schedules: legal, because `t′ ≤ t` means
the `t′` member can do anything the `t` member could, and `t ≤ a`
means the `t` member can take this movie. Same count, greedy's choice
adopted. The intuition: small free times are the flexible resource, so
spend the largest one that still fits and save the flexible ones for
movies that start earlier.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();

        // pack (end, start) so a plain sort orders by end time
        long[] mv = new long[n];
        for (int i = 0; i < n; i++) {
            long a = io.nextInt(), b = io.nextInt();
            mv[i] = (b << 31) | a;
        }
        shuffleSort(mv);

        // multiset: free time -> how many members have it
        TreeMap<Integer, Integer> free = new TreeMap<>();
        free.put(0, k);              // all k idle from time 0

        int count = 0;
        for (int i = 0; i < n; i++) {
            int b = (int) (mv[i] >>> 31);
            int a = (int) (mv[i] & 0x7FFFFFFFL);
            // best fit: busiest member still free by time a
            Map.Entry<Integer, Integer> e = free.floorEntry(a);
            if (e == null) continue; // nobody free in time
            int t = e.getKey(), c = e.getValue();
            if (c == 1) free.remove(t); else free.put(t, c - 1);
            free.merge(b, 1, Integer::sum);
            count++;
        }

        io.println(count);
        io.flush();
    }

    // shuffle first: kills quicksort's adversarial case
    static void shuffleSort(long[] x) {
        Random rnd = new Random();
        for (int i = x.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = x[i]; x[i] = x[j]; x[j] = t;
        }
        Arrays.sort(x);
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
| Enumerate subsets | `O(2ⁿ n)` | `O(n)` | Hopeless past n=32 |
| Greedy `k` passes | `O(kn)` | `O(n)` | TLE, and unproven |
| **Sort + TreeMap** | `O(n log n)` | `O(n)` | **Accepted** |

`n log n ≈ 2·10⁵ × 18 ≈ 4·10⁶` map operations — well inside 1.00 s
even with `Integer` boxing.

---

## 7. Gotchas

- **`floorEntry`, not `ceilingEntry` or `firstEntry`.** You want the
  greatest free time that is still `≤ a`. `firstEntry` (first fit)
  gives a wrong answer on inputs where a short early movie burns the
  one member who was needed later.
- **A member free at exactly `a` can watch the movie.** The bound is
  `t ≤ a`, so it is `floorEntry(a)` and not `floorEntry(a − 1)`. The
  statement's `a < b` guarantees no zero-length movie muddies this.
- **Seed the multiset with `k` copies of `0`, not one.** Storing a
  single `0 → 1` silently models a one-member club and passes the
  sample when `k = 2` only by luck.
- **Pack, do not box, the sort keys.** Sorting `2·10⁵` pairs as
  objects is toolkit trap 4. `(b << 31) | a` in a `long[]` orders by
  end time with zero allocation (shift 31 because `b ≤ 10⁹ < 2³¹`),
  and shuffling before `Arrays.sort` kills quicksort's adversarial
  case per toolkit §4.2.
- **The answer counts movies.** It never exceeds `n`, so `int` is
  enough — one of the few problems in this section where it is.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you reach for the right
  ordered structure. Candidates who know only heaps get stuck the
  moment they need "largest element at or below `x`" — naming
  `TreeMap.floorKey` (C++ `multiset::upper_bound`, Python
  `SortedList.bisect_right`) immediately is a strong signal.
- **The proof they will demand.** The two exchange arguments above.
  Say "exchange argument" out loud, then give the swap: it is the
  vocabulary that separates "I remember this greedy" from "I can
  justify this greedy."
- **The follow-up they ask next.** "Minimise the members needed to
  watch *everything*." That flips to LC 253 — sweep the endpoints and
  track peak concurrency. Same data, opposite objective, and now a
  min-heap really is the right tool.
- **Where the pattern transfers.** LC 253, 452, 435, 1353, 630 (course
  schedule with a regret heap), and every resource-allocation sweep:
  sort by deadline, keep the committed state in an ordered structure,
  query it by rank.
