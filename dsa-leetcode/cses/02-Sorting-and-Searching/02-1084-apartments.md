# 02. Apartments

> **CSES 1084** · [Task page](https://cses.fi/problemset/task/1084)
> **Difficulty** ★★★☆☆ · **Pattern** Sort both, two pointers, greedy
> **LeetCode cousin** Assign Cookies (LC 455) — the identical greedy
> with a one-sided tolerance instead of two
> **Harness** FastIO required

---

## 1. The problem

There are `n` applicants and `m` apartments. Applicant `i` wants size
`aᵢ` and will accept any apartment whose size is within `k` of that —
the closed interval `[aᵢ − k, aᵢ + k]`. Each applicant takes at most
one apartment and each apartment goes to at most one applicant.
Maximise the number of applicants who get one.

**Input.** Line 1: `n`, `m`, `k`. Line 2: the `n` desired sizes
`a₁ … aₙ`. Line 3: the `m` apartment sizes `b₁ … bₘ`.

**Output.** One integer — how many applicants get an apartment.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2·10⁵` |
| `k` | `0 ≤ k ≤ 10⁹` |
| `aᵢ`, `bᵢ` | `1 ≤ aᵢ, bᵢ ≤ 10⁹` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
4 3 5
60 45 80 60
30 60 75

Output
2
```

With `k = 5`: apartment `60` serves a `60`-applicant, and `75` serves
the `80`-applicant (`|80 − 75| = 5`, just inside). Apartment `30` fits
nobody — the smallest wish is `45`, needing at least `40`.

---

## 2. What is really being asked

**This is maximum bipartite matching in a costume.** Applicants on one
side, apartments on the other, an edge whenever `|aᵢ − bⱼ| ≤ k`. Run
Hopcroft-Karp and you are correct — and far past the time limit at
`2·10⁵` nodes per side.

**The structure that rescues it: edges are intervals on a line.**
Applicant `aᵢ` is connected not to an arbitrary subset of apartments
but to a contiguous *range* of them, once you sort by size. That is
what turns a matching problem into a greedy one — the same reason
interval scheduling has a greedy answer and general scheduling does
not.

**So the real question is: which apartment should the smallest
applicant take?** The smallest acceptable one — big apartments are the
scarce resource for big applicants, so never spend one on someone a
small apartment would satisfy. Section 4 proves it with an exchange
argument, which is the part an interviewer actually asks for.

---

## 3. Brute force

**The honest first idea, said out loud.** "For each applicant, walk
the apartment list, find any unused apartment within `k`, mark it
taken." Two nested loops and a `boolean[] used`.

**Cost.** Time `O(n · m)`, space `O(m)`.

```
n = m = 2·10⁵  ⇒  n·m = 4·10¹⁰ operations
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**And it is not even correct.** Taking the *first* acceptable
apartment in input order loses matches:

```
k = 1,  a = [3, 1],  b = [2, 4]

applicant 3 accepts [2,4] → grabs apartment 2
applicant 1 accepts [0,2] → only 4 is left, no fit
                                          total = 1

optimal:  3 ↔ 4   and   1 ↔ 2            total = 2
```

**Read it as:** applicant `3` spent the apartment that only applicant
`1` could use, when a bigger one would have served it just as well.
Sorting both sides is exactly what removes that failure mode.

---

## 4. Optimal approach

Sort both arrays. Walk two pointers forward, never backwards.

```
 a (wishes)      45   60   60   80      ↑ = i
 b (apartments)  30   60   75           ↑ = j

 b[j] < a[i]-k → flat too small for EVERY remaining
                 applicant (they only grow)      → j++
 b[j] > a[i]+k → no remaining flat fits a[i]     → i++
 otherwise     → match,                            i++ j++

 trace, k = 5:
 a=45 b=30   30 < 40   drop flat 30        j=1
 a=45 b=60   60 > 50   drop applicant 45   i=1
 a=60 b=60   fits      matched=1           i=2 j=2
 a=60 b=75   75 > 65   drop applicant 60   i=3
 a=80 b=75   75 ≥ 75   matched=2           i=4 j=3
```

**The exchange argument — say this in the interview.** Let `a` be the
smallest unmatched applicant and `b` the smallest apartment that fits
it. Take any optimal solution `OPT` and turn it into one that pairs
`a` with `b` without losing a match:

1. If `OPT` leaves `a` unserved and gives `b` to some `a′`, reassign
   `b` to `a` and drop `a′`. The count is unchanged, and `b` fits `a`
   by construction.
2. If `OPT` gives `a` some `b′` and gives `b` to some `a′`, swap them.
   The swap is legal: `a ≤ a′` and `b ≤ b′`, so `b′ ≤ a + k ≤ a′ + k`
   (`b′` fitted `a`) and `b′ ≥ b ≥ a′ − k` (`b` fitted `a′`) — hence
   `b′` fits `a′`; and `b` fits `a` by construction.
3. If `OPT` leaves `b` unused, hand it to `a` and release whatever `a`
   had. Count unchanged.

**Read it as:** every optimal solution can be rewritten to contain the
greedy's first pair without getting worse, so the greedy's first pair
is safe; induct on the rest.

**The steps.** Read both arrays; shuffle-then-sort both (toolkit trap
4); run the two pointers with the three cases above; print the count.

**Invariant.** At every step the best achievable total equals
`matched` plus the optimum of the untouched suffixes `a[i…]`, `b[j…]`
— each advance either commits a provably safe pair or drops an
element that cannot appear in any solution over what remains.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), k = io.nextInt();

        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();
        int[] b = new int[m];
        for (int j = 0; j < m; j++) b[j] = io.nextInt();

        shuffleSort(a);
        shuffleSort(b);

        int i = 0, j = 0, matched = 0;
        while (i < n && j < m) {
            long lo = (long) a[i] - k;   // long: free insurance
            long hi = (long) a[i] + k;
            if (b[j] < lo) {
                j++;                    // flat too small for all
            } else if (b[j] > hi) {
                i++;                    // nothing left fits a[i]
            } else {
                matched++; i++; j++;    // safe pair (see §4)
            }
        }

        io.println(matched);
        io.flush();
    }

    // shuffle first: kills quicksort's adversarial worst case
    static void shuffleSort(int[] x) {
        Random rnd = new Random();
        for (int p = x.length - 1; p > 0; p--) {
            int q = rnd.nextInt(p + 1);
            int t = x[p]; x[p] = x[q]; x[q] = t;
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
| Nested scan | `O(n·m)` | `O(m)` | TLE (~400 s) |
| Hopcroft-Karp | `O(E√V)` | `O(E)` | TLE — `E` is `O(n·m)` |
| Sort + `TreeMap` | `O(n log n)` | `O(m)` boxed | Accepted, slower |
| Sort + two pointers | `O(n log n)` | `O(n+m)` | **Accepted**, best |

---

## 7. Gotchas

- **`aᵢ + k` fits `int`, but only just.** `10⁹ + 10⁹ = 2·10⁹` against
  `Integer.MAX_VALUE = 2.147·10⁹` — 7% of headroom. It survives, and
  the `(long)` cast costs nothing. Take the cast; toolkit trap 3
  punishes the habit of counting on margins like that.
- **Both arrays must be sorted.** Sorting only the applicants leaves
  the apartment pointer able to move backwards, and the greedy
  argument collapses.
- **Advance exactly one pointer per rejection.** Advancing both on a
  mismatch silently throws away a usable apartment.
- **A `TreeMap` + `ceilingKey` also works** and is also `O(n log n)`,
  but it boxes every key and allocates a node per flat — traps 6 and 7.
- **`k = 0` is legal.** The interval degenerates to a point and the
  answer becomes "how many values the two multisets share". The same
  loop handles it — no special case.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can *prove* the greedy.
  Anyone can write two pointers; the signal is the exchange argument —
  "take any optimal solution, swap the two assignments, show it stays
  legal and the same size". Rehearse §4's three cases until they are
  one fluent paragraph.
- **The follow-up they ask next.** "Why does sorting make the greedy
  safe?" Because it makes both rejection rules *monotone*: a discarded
  element cannot help anyone still waiting. Monotonicity is the
  precondition for every two-pointer proof.
- **The harder follow-up.** "Maximise total satisfaction, not match
  count." The greedy dies and you are into min-cost matching
  (Hungarian) — knowing where a greedy's licence ends is worth as
  much as knowing the greedy.
- **Where the pattern transfers.** LC 455 (Assign Cookies) is this
  problem with one-sided tolerance, LC 881 (Boats to Save People) and
  LC 11 (Container With Most Water) are the same sorted-two-pointer
  skeleton with different admission tests.
