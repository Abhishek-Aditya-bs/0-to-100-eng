# 33. Array Division

> **CSES 1085** · [Task page](https://cses.fi/problemset/task/1085)
> **Difficulty** ★★★☆☆ · **Pattern** Binary search on the answer
> **LeetCode cousin** Split Array Largest Sum (LC 410) — identical;
> LC 1011 is the same problem wearing a shipping costume
> **Harness** FastIO required

---

## 1. The problem

Split an array of `n` positive integers into exactly `k` contiguous
subarrays. Each split has a cost: the largest of the `k` subarray
sums. Report the smallest cost achievable.

**Input.** First line: `n` and `k`. Second line: `x₁ … xₙ`.

**Output.** One integer — the maximum subarray sum in the best split.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `k` | `1 ≤ k ≤ n` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` — all **positive** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 3
2 4 7 3 5

Output
8
```

The split `[2,4] [7] [3,5]` has sums `6, 7, 8`, so it costs `8`. No
three-way split of this array costs less — `7` would force four parts.

---

## 2. What is really being asked

**You cannot search the splits; you can search the answers.** The
number of ways to cut `n` elements into `k` pieces is a binomial
coefficient — astronomical. But the *answer* is one integer in a range
you can write down: at least `max xᵢ` (some part holds that element),
at most `Σ xᵢ` (one part holds everything). That is `2·10¹⁴` values,
and `log₂` of it is `48`.

**Read it as:** stop enumerating solutions, start testing candidate
answers — there are far fewer of those, and they are ordered.

- `max xᵢ` — the largest single element, an unavoidable floor
- `Σ xᵢ` — the total, the cost of never cutting at all

**The reframe that makes binary search legal.** Turn the optimisation
question "what is the smallest max-part-sum?" into a decision
question: **"with a cap of `C` per part, can I finish in `k` parts or
fewer?"** Call that `feasible(C)`. If a cap of `C` works, then `C + 1`
works too — the same split is still legal. So `feasible` is a monotone
predicate:

```
 C      … 6   7   8   9   10 …
 ok?      ✗   ✗   ✓   ✓   ✓
                  ▲
          the first ✓ is the answer
```

**And the decision question has a greedy answer.** Given a cap, the
fewest parts you can finish in is found by being as greedy as
possible: keep adding elements to the current part until one more
would exceed the cap, then cut. `O(n)` per test. Optimisation problem
solved by `48` linear scans.

---

## 3. Brute force

**Said out loud.** "Dynamic programming. Let `dp[i][j]` be the best
cost of splitting the first `i` elements into `j` parts. Then
`dp[i][j] = min over t < i of max(dp[t][j−1], sum(t+1 … i))`." That
is correct, it is the textbook answer, and it is the one an
interviewer will accept if you cannot find the search.

**Cost.** Time `O(n²k)`, space `O(nk)`.

```
n = 2·10⁵, k up to n
states  = n·k          = 4·10¹⁰ cells (memory alone is hopeless)
work    = n·k·n        = 8·10¹⁵ operations
Java ≈ 10⁸ ops/s       ⇒  ~10⁸ s  ⇒  TLE by ~8 orders
```

**Read it as:** the DP table alone would need forty billion cells, far
past `512 MB`, before a single transition is computed.

- `n·k` — one state per (prefix length, parts used) pair

The DP is not merely slow, it is unbuildable — and a correct idea you
cannot even allocate is the signal to stop searching the solution
space and start searching the answer space.

---

## 4. Optimal approach

Binary search the cap. For each candidate, run the greedy packer and
compare its part count against `k`.

```
 a = 2  4  7  3  5        k = 3    max = 7    sum = 21

 cap = 7 : [2 4] [7] [3] [5]          → 4 parts  > k   ✗
 cap = 8 : [2 4] [7] [3 5]            → 3 parts  ≤ k   ✓
 cap = 9 : [2 4] [7] [3 5]            → 3 parts  ≤ k   ✓

 search space
   7   8   9  10 … 21
   ✗   ✓   ✓   ✓    ✓
   │   └── first feasible cap = 8 = answer
   └── lo starts here (max element), hi starts at 21 (sum)
```

**The steps.**

1. `lo = max xᵢ`, `hi = Σ xᵢ`. Both are valid bounds: `lo − 1` is
   always infeasible, `hi` is always feasible.
2. While `lo < hi`: `mid = lo + (hi − lo)/2`.
3. If `parts(mid) ≤ k`, the answer is `mid` or smaller: `hi = mid`.
   Otherwise it is larger: `lo = mid + 1`.
4. Print `lo`.

**Invariant.** The answer always lies in `[lo, hi]`. Each iteration
halves that interval without ever excluding the answer, so when
`lo == hi` that single value is it. `⌈log₂(2·10¹⁴)⌉ = 48` iterations.

**The greedy, and why it is optimal — the exchange argument.**

Claim: filling each part as full as the cap allows uses the fewest
parts. Let `g₁ < g₂ < …` be the greedy cut positions and
`o₁ < o₂ < …` those of any valid split under the same cap. Induct:
`g₁ ≥ o₁`, because greedy stops only when adding the next element
would break the cap, so no other first part reaches further.

Suppose `gᵢ ≥ oᵢ`. The optimal solution's part `i+1` covers
`(oᵢ, oᵢ₊₁]` and fits under the cap. Greedy's part `i+1` starts at
`gᵢ ≥ oᵢ`, so it faces a **suffix** of that segment; because all `xᵢ`
are positive, a suffix sums to no more than the whole, so greedy can
reach at least `oᵢ₊₁` too — hence `gᵢ₊₁ ≥ oᵢ₊₁`.

Greedy is never behind, so it never needs more parts. **Positivity is
what carries the argument** — with a negative element a shorter prefix
could sum higher and the induction collapses.

**Fewer than `k` parts is fine.** If greedy finishes in `m < k` parts
then `m < n`, so some part holds two elements and can be cut again
without raising any sum. You can always pad up to exactly `k` — which
is why the test is `≤ k`, not `== k`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();
        int[] a = new int[n];

        long lo = 0, hi = 0;
        for (int i = 0; i < n; i++) {
            a[i] = io.nextInt();
            lo = Math.max(lo, a[i]);   // a part must hold the max
            hi += a[i];                // one part holds everything
        }

        while (lo < hi) {              // smallest feasible cap
            long mid = lo + (hi - lo) / 2;
            if (parts(a, mid) <= k) hi = mid;
            else lo = mid + 1;
        }

        io.println(lo);
        io.flush();
    }

    // fewest parts with every part sum <= cap; cap >= max(a)
    static int parts(int[] a, long cap) {
        int count = 1;
        long cur = 0;
        for (int v : a) {
            if (cur + v > cap) { count++; cur = v; }
            else cur += v;
        }
        return count;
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
| Enumerate all splits | exponential | — | Hopeless |
| Interval DP | `O(n²k)` | `O(nk)` | MLE before TLE |
| **Binary search + greedy** | `O(n log Σ)` | `O(n)` | **Accepted** |

`n log Σ ≈ 2·10⁵ × 48 ≈ 10⁷` operations — comfortably inside 1.00 s.

---

## 7. Gotchas

- **`hi` and the running sums must be `long`.** `Σ xᵢ` reaches
  `2·10¹⁴`. An `int` upper bound wraps negative and the search returns
  nonsense. Toolkit trap 3.
- **Start `lo` at `max xᵢ`, not at `0` or `1`.** With a smaller cap
  the greedy would have to place an element that alone exceeds the
  cap; the code above would happily set `cur = v` and report a part
  count that is a lie. Seeding `lo` at the max makes that state
  unreachable instead of handling it.
- **Move `hi = mid`, never `hi = mid − 1`.** You are hunting the
  first `true` in a monotone predicate and `mid` is itself a
  candidate: `hi = mid − 1` discards the answer, and `lo = mid` in
  place of `mid + 1` hangs the loop. Write `mid` as
  `lo + (hi − lo)/2` out of habit, so the same code is safe on `int`
  bounds.
- **The greedy needs positive values.** Its proof leans on "a suffix
  sums to no more than the whole"; with negatives, both the greedy and
  the monotonicity of `feasible` break.
- **Output is the cost, not the split** — not the part sums, not the
  cut indices.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you recognise the
  "minimise the maximum" shape. Those four words, plus a monotone
  feasibility check, are the binary-search-on-answer signature, and
  saying it out loud in the first minute is the whole differentiator.
- **The proof they will demand.** Two: that `feasible` is monotone (a
  larger cap keeps every legal split legal) and that the greedy packer
  is optimal (the exchange argument above). Rehearse the second — it
  is the one candidates hand-wave and interviewers push on.
- **The follow-up they ask next.** "Now print one optimal split." Run
  the greedy once more at the found cap and emit the cuts — the search
  gives you the cost, a final replay gives you the witness.
- **Where the pattern transfers.** LC 410, 1011, 875 (Koko), 1482,
  1552, 2064, and every "minimise the maximum load / maximise the
  minimum gap" question. The recipe never changes: bound the answer,
  write `feasible(C)` in `O(n)`, prove monotonicity, binary search.
