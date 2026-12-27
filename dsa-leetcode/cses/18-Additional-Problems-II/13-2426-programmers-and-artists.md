# 13. Programmers and Artists

> **CSES 2426** · [Task page](https://cses.fi/problemset/task/2426)
> **Difficulty** ★★★★☆ · **Pattern** Exchange sort + prefix/suffix heaps
> **LeetCode cousin** Two City Scheduling (1029), with a "hire nobody" option
> **Harness** FastIO required

## 1. The problem

`n` people apply for jobs. Person `i` has a programming skill `x_i` and
an artistic skill `y_i`. You must hire **exactly** `a` programmers and
**exactly** `b` artists. One person fills at most one role, and the
remaining `n - a - b` people are not hired at all. Maximise the sum of
the skills that actually get used.

**Input.** First line `a b n`. Then `n` lines, each `x_i y_i`.

**Output.** One integer: the maximum total skill.

| Symbol | Meaning | Range |
|---|---|---|
| `n` | applicants | `1 ≤ n ≤ 2·10⁵` |
| `a`, `b` | roles to fill | `0 ≤ a, b`, `a + b ≤ n` |
| `x_i`, `y_i` | the two skills | `1 ≤ x, y ≤ 10⁹` |

**Example**

```
Input             Output
2 1 4             20
3 7
9 8
1 5
4 2
```

Hire persons 2 and 4 as programmers (`9 + 4 = 13`) and person 1 as an
artist (`7`). Person 3 goes unhired. Note that the best raw `y` belongs
to person 2 (`y = 8`) — who is worth far more as a programmer.

## 2. What is really being asked

**This is a two-colour assignment problem, not a "take the top k" problem.**
Every greedy that looks at one column in isolation dies on the example
above: person 2 is simultaneously the best programmer and the second
best artist. What matters is not `x_i` or `y_i` alone but the **regret**
`x_i - y_i` — how much you lose by using this person as an artist
rather than as a programmer.

**The key structural fact.** Sort everybody by `x_i - y_i` descending.
Then some optimal solution puts **all its programmers strictly to the
left of all its artists**. Proof by exchange: if programmer `j` sits to
the right of artist `i`, swapping their roles changes the total by
`(x_i - y_i) - (x_j - y_j) ≥ 0`, so the swap never hurts.

**What is left after that.** Once the order is fixed, a solution is
just a cut position `k`: programmers come from the prefix `[0, k)`,
artists from the suffix `[k, n)`, and inside each side you simply take
the best ones. So: for every cut `k`, best `a` values of `x` on the
left plus best `b` values of `y` on the right, maximised over `k`.

## 3. Brute force

**The honest first idea.** Enumerate which `a` people are programmers,
then which `b` of the rest are artists, and sum.

**Cost.** Time `O(C(n,a) · C(n-a,b) · n)`, space `O(n)`.

```
n = 2·10⁵, a = b = n/3
C(n, a) is astronomically larger than 10¹⁰⁰
Java does ~10⁸ simple ops/s  ⇒  heat death, not TLE
```

**The first repair, and why it also fails.** "Take the `a` largest
`x`, then the `b` largest `y` among the leftovers." It is `O(n log n)`
and it is wrong, because the two roles compete for the same people.
Minimal killer, `a = 1`, `b = 1`:

```
people: (10, 10) and (9, 1)
greedy: best x = 10 (person 1), then best leftover y = 1  → 11
optimal: person 2 programs (9), person 1 paints (10)      → 19
```

Greedy burned the only good artist on a job that person 2 could almost
do. No single-column rule sees that trade; you have to compare
`x_i - y_i` across people.

## 4. Optimal approach

Sort by `x - y` descending. The picture for the sample
(`d = x - y`, sorted `(4,2) (9,8) (1,5) (3,7)`):

```
 index      0        1        2        3
 person   (4,2)    (9,8)    (1,5)    (3,7)
 d = x-y    +2       +1       -4       -4
          ┌──────────────────┬──────────────────┐
          │  programmer side │   artist side    │
          │   take best a x  │  take best b y   │
          └──────────────────┴──────────────────┘
                             ▲
                          cut k

 k = 2 : best 2 x in {4,9} = 13 | best 1 y in {5,7} =  7 → 20
 k = 3 : best 2 x in {4,9,1} = 13 | best 1 y in {7}  =  7 → 20
```

The cut may sit anywhere in `a ≤ k ≤ n - b`; both ends must leave
enough people for their side.

**The two sweeps.** Define

```
pre[k] = max sum of a values of x chosen from indices 0 .. k-1
suf[k] = max sum of b values of y chosen from indices k .. n-1
```

**Read it as:** `pre` looks left and hires programmers, `suf` looks
right and hires artists; they meet at the cut.

- `pre[k]` is only meaningful for `k ≥ a`, `suf[k]` only for `k ≤ n-b`.

Both are the classic running top-`c` sum, one pass each with a
**min-heap of size `c`**: push the new value, and if the heap now holds
`c + 1` items pop the smallest and subtract it. The heap then always
holds exactly the `c` largest seen so far.

Steps: pack `(x - y + 10⁹) << 20 | index` into a `long`, shuffle, sort,
and read backwards into primitive `sx[]`, `sy[]`; sweep left with a
size-`a` heap for `pre[]`; sweep right with a size-`b` heap for
`suf[]`; answer `max(pre[k] + suf[k])` over `k = a .. n-b`.

**Invariant.** After step `k` of the left sweep, the heap contains
exactly the `min(k, a)` largest `sx` values among the first `k`, and
the running sum equals their total.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int[] h;      // binary min-heap of skills
    static int hn;

    static void push(int v) {
        h[hn] = v;
        int i = hn++;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (h[p] <= h[i]) break;
            int t = h[p]; h[p] = h[i]; h[i] = t;
            i = p;
        }
    }

    static int pop() {
        int top = h[0];
        h[0] = h[--hn];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, s = i;
            if (l < hn && h[l] < h[s]) s = l;
            if (r < hn && h[r] < h[s]) s = r;
            if (s == i) break;
            int t = h[s]; h[s] = h[i]; h[i] = t;
            i = s;
        }
        return top;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int a = io.nextInt(), b = io.nextInt(), n = io.nextInt();
        int[] x = new int[n], y = new int[n];
        long[] key = new long[n];
        for (int i = 0; i < n; i++) {
            x[i] = io.nextInt();
            y[i] = io.nextInt();
            long d = x[i] - y[i] + 1_000_000_000L;   // >= 0
            key[i] = (d << 20) | i;                  // n < 2^20
        }
        Random rnd = new Random(987654321L);         // anti-quicksort
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = key[i]; key[i] = key[j]; key[j] = t;
        }
        Arrays.sort(key);

        int[] sx = new int[n], sy = new int[n];
        for (int i = 0; i < n; i++) {             // descending x-y
            int id = (int) (key[n - 1 - i] & ((1 << 20) - 1));
            sx[i] = x[id]; sy[i] = y[id];
        }

        h = new int[n + 2];
        long[] pre = new long[n + 1];
        hn = 0; long s = 0;
        for (int k = 1; k <= n; k++) {            // best a x in [0,k)
            push(sx[k - 1]); s += sx[k - 1];
            if (hn > a) s -= pop();
            pre[k] = s;
        }
        long[] suf = new long[n + 1];
        hn = 0; s = 0;
        for (int k = n - 1; k >= 0; k--) {        // best b y in [k,n)
            push(sy[k]); s += sy[k];
            if (hn > b) s -= pop();
            suf[k] = s;
        }

        long best = Long.MIN_VALUE;
        for (int k = a; k <= n - b; k++)
            best = Math.max(best, pre[k] + suf[k]);
        io.println(best);
        io.flush();
    }

    // ---------- reusable harness ----------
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

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Enumerate both role sets | `O(C(n,a)·C(n-a,b)·n)` | `O(n)` | never finishes |
| Top-`a` x, then top-`b` y | `O(n log n)` | `O(n)` | fast and **wrong** |
| Sort by `x-y` + two heap sweeps | `O(n log n)` | `O(n)` | ~40 ms, AC |

## 7. Gotchas

- **`long` for every sum.** `2·10⁵ × 10⁹ = 2·10¹⁴`, which overflows
  `int` by five orders of magnitude (toolkit §4.1).
- **`a` or `b` can be 0.** The heap code must survive a capacity of
  zero: after `push` the size is 1, `hn > 0` is true, so it pops
  immediately and the running sum stays `0`. Write it in that order or
  you get an `ArrayIndexOutOfBounds` on the empty heap.
- **The cut range is `a ≤ k ≤ n - b`.** Outside it one side lacks
  people and `pre`/`suf` hold junk partial sums.
- **Offset before packing.** `x - y` goes negative; shifting a negative
  `long` left keeps the sign bit and destroys the ordering. Add `10⁹`
  first so the key is non-negative (toolkit §4.2).
- **Ties in `x - y` are free.** Any order among equal keys is optimal,
  which is exactly what the exchange argument proves.

## 8. Interview angle

- The interviewer wants to hear **"sort by the difference"** and then a
  clean exchange argument. Say it as a swap: if a programmer sits to
  the right of an artist in `x-y` order, swapping roles cannot lose.
  That single sentence is the whole problem.
- The follow-up is **"what if there were three roles"**. That breaks
  sort-by-difference completely and becomes min-cost max-flow — see
  Grid Puzzle II, file 18 in this folder.
- Transfers directly to **Two City Scheduling (LC 1029)** — same
  sort-by-difference move — and to **Maximum Subsequence Score
  (LC 2542)**, which is the same "sort, then sweep a size-`k` min-heap"
  skeleton.
