# 03. Ferris Wheel

> **CSES 1090** · [Task page](https://cses.fi/problemset/task/1090)
> **Difficulty** ★★★☆☆ · **Pattern** Sort, lightest-with-heaviest greedy
> **LeetCode cousin** Boats to Save People (LC 881) — the same problem
> with the words changed
> **Harness** FastIO required

---

## 1. The problem

`n` children want to ride. Each gondola carries **at most two**
children and their combined weight may not exceed `x`. Every child
must ride. Use as few gondolas as possible.

**Input.** Line 1: `n` and `x`. Line 2: the `n` weights `p₁ … pₙ`.

**Output.** One integer — the minimum number of gondolas.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x` | `1 ≤ x ≤ 10⁹` |
| `pᵢ` | `1 ≤ pᵢ ≤ x` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
4 10
7 2 3 9

Output
3
```

`9` cannot share with anyone (`9 + 2 = 11 > 10`), so it rides alone.
`7 + 2 = 9` fits, so those two share. `3` is left over and rides
alone. Three gondolas — and no arrangement uses two.

> `pᵢ ≤ x` is guaranteed, so no child is too heavy to ride at all and
> the answer always exists.

---

## 2. What is really being asked

**This is bin packing with bins of capacity 2.** General bin packing
is NP-hard; cap the items per bin at two and it collapses into a
matching problem on a line, which has a greedy answer.

**Reframe it as "how many pairs can I form?"** Every child rides, so
if you form `q` valid pairs the answer is `n − q`: each pair saves
exactly one gondola over the all-alone baseline of `n`. Minimising
gondolas is *maximising the number of pairs*, and that is a cleaner
thing to reason about.

**The greedy that works is lightest-with-heaviest, not
heaviest-with-heaviest.** The heaviest child is the most constrained
— the fewest partners can ride with them. So resolve that child
first: either the *lightest* remaining child fits alongside (in which
case nobody else could have done better) or nobody fits and they ride
alone. That is the whole algorithm, and §4 proves it.

---

## 3. Brute force

**The honest first idea, said out loud.** "Try every way to partition
the children into pairs and singletons, keep the cheapest." That is
the definition of the problem, not an algorithm.

**Cost.** The number of ways to pair up `2m` items is the double
factorial `(2m − 1)!!`, which outgrows any exponential.

```
n = 20     ⇒  19!! = 654 729 075 pairings  (~6.5 s already)
n = 2·10⁵  ⇒  astronomically past any budget
```

**The realistic bad answer is the wrong greedy.** "Pair the two
lightest children, repeat." It sounds efficient and it loses:

```
x = 10,  p = [1, 5, 5, 9]

two-lightest:   {1,5}  then 5+9 = 14 > 10
                so     {1,5} {5} {9}      → 3 gondolas
lightest+heaviest:     {1,9} {5,5}        → 2 gondolas
```

**Read it as:** spending the light child `1` on a partner who did not
need help wastes the only seat the heavy child `9` could ever share.

---

## 4. Optimal approach

Sort. Put one pointer at each end. Repeatedly resolve the heaviest
child still waiting.

```
 sorted   2    3    7    9          x = 10
          ↑              ↑
          lo             hi

 lo+hi ≤ x → they ride together, lo++ and hi--
 lo+hi > x → hi rides ALONE (nobody lighter exists), hi--
 either way one gondola departs and hi moves left.

 trace:
 lo=2 hi=9   2+9 = 11 > 10   9 alone      g=1  hi→7
 lo=2 hi=7   2+7 =  9 ≤ 10   pair {2,7}   g=2  lo→3 hi→3
 lo=hi=3     one child left   3 alone      g=3  done
```

**The exchange argument — say this in the interview.** Let `a` be the
lightest child and `b` the heaviest.

1. **If `a + b > x`, `b` riding alone is forced, not chosen.** Every
   other child weighs at least `a`, so every other child `c` gives
   `c + b ≥ a + b > x`. No legal partner exists.
2. **If `a + b ≤ x`, some optimal solution pairs `a` with `b`.** Take
   an optimal solution `OPT`. If `OPT` pairs `a` with `u` and `b` with
   `v`, rewrite it as `{a, b}` and `{u, v}`. That is legal: `a + b ≤ x`
   by assumption, and `u + v ≤ b + v ≤ x` because `u ≤ b` (`b` is the
   heaviest) and `b + v ≤ x` held in `OPT`. The gondola count is
   unchanged. If instead one of them was riding alone, the same swap
   works and again does not increase the count.

**Read it as:** whatever the optimal arrangement is, you can always
rearrange it so the lightest and heaviest ride together, without ever
needing more gondolas — so taking that pair first is never a mistake.

- `u ≤ b` is the load-bearing step: it is true only because the array
  is sorted and `b` is the current maximum.

**The steps.** Sort ascending; `lo = 0`, `hi = n − 1`, `g = 0`; while
`lo ≤ hi`: if `lo == hi` the last child rides alone, count one and
stop; otherwise if `p[lo] + p[hi] ≤ x` advance `lo`; in both cases
count one gondola and decrement `hi`.

**Invariant.** Every iteration removes the heaviest waiting child and
adds exactly one gondola, and that gondola is part of some optimal
solution for the children removed so far — so `g` is optimal for the
prefix at all times.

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
        int n = io.nextInt(), x = io.nextInt();

        int[] p = new int[n];
        for (int i = 0; i < n; i++) p[i] = io.nextInt();
        shuffleSort(p);

        int lo = 0, hi = n - 1, gondolas = 0;
        while (lo <= hi) {
            if (lo == hi) {            // one child left over
                gondolas++;
                break;
            }
            if ((long) p[lo] + p[hi] <= x) lo++;   // they pair up
            gondolas++;                // heaviest departs regardless
            hi--;
        }

        io.println(gondolas);
        io.flush();
    }

    // shuffle first: kills quicksort's adversarial worst case
    static void shuffleSort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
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
| All pairings | `O((n−1)!!)` | `O(n)` | Hopeless past `n ≈ 20` |
| Lightest-pair greedy | `O(n log n)` | `O(n)` | **Wrong answer** |
| Sort + two pointers | `O(n log n)` | `O(n)` | **Accepted**, best |

---

## 7. Gotchas

- **`p[lo] + p[hi]` can reach `2·10⁹`.** `Integer.MAX_VALUE` is
  `2.147·10⁹`, so it fits — with 7% to spare. Cast one operand to
  `long` anyway; toolkit trap 3 is about not relying on margins.
- **`lo == hi` must be its own branch.** Without it the loop pairs a
  child with themselves, halving the last gondola away and printing
  `n − 1` style answers on odd inputs.
- **Odd `n` and `n = 1` are legal.** `n = 1` must print `1`, not `0` —
  the `lo == hi` branch is what gets that right.
- **`hi--` happens on both branches.** A common bug is decrementing
  `hi` only when a pair forms, which loops forever on a lone heavy
  child.
- **Sort a shuffled `int[]`, never an `Integer[]`.** Toolkit trap 4;
  boxing `2·10⁵` weights is pure waste here.

---

## 8. Interview angle

- **What the interviewer probes.** The exchange argument, again. The
  giveaway phrase they want is "the heaviest element is the most
  constrained, so resolve it first" — that is the reusable heuristic
  behind this whole family of problems.
- **The follow-up they ask next.** "What if a gondola holds three?"
  The greedy breaks; capacity-3 bin packing is NP-hard, so you switch
  to an approximation (first-fit-decreasing, ratio 11/9) or a DP over
  small `n`. Knowing *where* the greedy stops being valid is the
  senior-level answer.
- **Where the pattern transfers.** LC 881 (Boats to Save People) is
  identical. The opposite-ends two-pointer skeleton also drives LC 11
  (Container With Most Water), LC 167 (Two Sum II) and LC 15 (3Sum).
