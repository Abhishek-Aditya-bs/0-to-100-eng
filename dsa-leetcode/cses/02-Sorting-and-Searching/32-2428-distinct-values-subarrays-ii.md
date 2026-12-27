# 32. Distinct Values Subarrays II

> **CSES 2428** · [Task page](https://cses.fi/problemset/task/2428)
> **Difficulty** ★★★☆☆ · **Pattern** Sliding window, count at-most-k
> **LeetCode cousin** Subarrays with K Different Integers (LC 992) —
> this is its `atMost(k)` helper, standing alone
> **Harness** FastIO required

---

## 1. The problem

You are given an array of `n` integers. Count the contiguous
subarrays that contain **at most `k` distinct values**.

**Input.** First line: `n` and `k`. Second line: `x₁ … xₙ`.

**Output.** One integer — the number of such subarrays.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `k` | `1 ≤ k ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` — values are huge, `n` is not |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 2
1 2 3 1 1

Output
10
```

Of the `15` subarrays, five hold three distinct values —
`[1,2,3]`, `[1,2,3,1]`, `[1,2,3,1,1]`, `[2,3,1]`, `[2,3,1,1]` — and
the other `10` do not.

---

## 2. What is really being asked

**"At most" is the magic word.** That constraint is *monotone in the
window*: if `a[lo … hi]` has at most `k` distinct values, so does
every sub-window of it. Shrinking never makes a window illegal, and
extending never rescues an illegal one — exactly the property a
two-pointer window needs.

**Which turns counting into an arithmetic series.** Fix the right end
`hi` and let `lo` be the **smallest** left end that keeps the window
legal. Then the legal windows ending at `hi` are exactly
`[lo, hi], [lo+1, hi], …, [hi, hi]` — there are `hi − lo + 1` of them,
and you add that number in `O(1)` instead of enumerating them.

```
answer = Σ over hi of (hi − lo(hi) + 1)
```

**Read it as:** sum, over every right endpoint, the count of valid
left endpoints for it.

- `Σ` (sigma) — "add up over all values of the index below it"
- `lo(hi)` — the leftmost legal start for the window ending at `hi`;
  it is non-decreasing in `hi`, which is what makes the scan linear

**The quieter problem: values reach `10⁹`.** You need "how many
copies of this value are in the window", and toolkit trap 6 forbids a
`HashMap` in the hot loop. At most `n` distinct values can appear, so
sort once, compress them to `0 … n−1`, and the frequency table becomes
a plain `int[n]`.

---

## 3. Brute force

**Said out loud.** "For each start `i`, extend `j` rightwards keeping
a set of the values seen; stop when the set exceeds `k`; add `j − i`
to the answer." Correct, and it is the window algorithm with the left
pointer reset every time — which is the only thing wrong with it.

**Cost.** Time `O(n²)` worst case, space `O(n)`.

```
all values distinct, k = 1:
  each start scans only 1 step        → fast, misleading
all values equal, k = 1:
  each start scans to the end
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ steps
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the bad case is a long run of repeats, where every
start re-walks the whole suffix — twenty billion steps, two hundred
seconds, two hundred times the budget.

- `n²/2` — the average start scans half the array

The fix is not a better data structure — it is noticing that the left
pointer computed for `hi` is never too far right for `hi + 1`, so it
should never be reset.

---

## 4. Optimal approach

Extend `hi` by one, updating the frequency table. If the distinct
count exceeds `k`, retract `lo` until it does not. Then add
`hi − lo + 1`.

```
 a =   1   2   3   1   1          k = 2

 hi=0  [1]                  dist=1   += 1     lo=0
 hi=1  [1  2]               dist=2   += 2     lo=0
 hi=2  [1  2  3]            dist=3   > k, shrink
          [2  3]            dist=2   += 2     lo=1
 hi=3     [2  3  1]         dist=3   > k, shrink
             [3  1]         dist=2   += 2     lo=2
 hi=4        [3  1  1]      dist=2   += 3     lo=2
                                      total = 10
```

`lo` moves `0 → 0 → 1 → 2 → 2`: forward only. `hi` takes `n` steps and
`lo` takes at most `n`, so the whole scan is `O(n)` pointer motion
regardless of how much shrinking any single step does.

**The steps.**

1. Compress the values: sort a copy, then replace each `xᵢ` by the
   index of its first occurrence in the sorted copy. Now every value
   is in `0 … n−1`.
2. `cnt = new int[n]`, `distinct = 0`, `lo = 0`, `ans = 0`.
3. For `hi = 0 … n−1`: if `cnt[a[hi]]++ == 0`, `distinct++`.
4. While `distinct > k`: take `v = a[lo++]`; if `--cnt[v] == 0`,
   `distinct--`.
5. `ans += hi − lo + 1`.
6. Print `ans`.

**Invariant.** After step 4, `lo` is the smallest index for which
`a[lo … hi]` holds at most `k` distinct values, `cnt` is the exact
frequency table of that window, and `distinct` is the number of its
non-zero entries. Step 5 then counts every legal window ending at
`hi`, once each — so no subarray is counted twice, and none is missed.

**Why `lo` never moves back.** Adding an element can only keep the
distinct count the same or raise it, so a left end that was already
illegal cannot become legal. Monotonicity in one line.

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
        int n = io.nextInt(), k = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        // compress values into 0..n-1 so counts fit an int[]
        int[] s = a.clone();
        shuffleSort(s);
        for (int i = 0; i < n; i++) a[i] = lowerBound(s, a[i]);

        int[] cnt = new int[n];
        long ans = 0;              // up to 2e10, must be long
        int lo = 0, distinct = 0;
        for (int hi = 0; hi < n; hi++) {
            if (cnt[a[hi]]++ == 0) distinct++;
            while (distinct > k) {
                int v = a[lo++];
                if (--cnt[v] == 0) distinct--;
            }
            ans += hi - lo + 1;    // every left end in [lo, hi]
        }

        io.println(ans);
        io.flush();
    }

    // first index with s[index] >= key
    static int lowerBound(int[] s, int key) {
        int lo = 0, hi = s.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (s[mid] < key) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    // shuffle first: kills quicksort's adversarial case
    static void shuffleSort(int[] x) {
        Random rnd = new Random();
        for (int i = x.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = x[i]; x[i] = x[j]; x[j] = t;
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
| Restart scan per start | `O(n²)` | `O(n)` | TLE (~200 s) |
| Window + `HashMap` | `O(n)` avg | `O(n)` boxed | Passes, tight |
| **Compress + window** | `O(n log n)` | `O(n)` ints | **Accepted** |

The `log n` is the one compression sort; the window is strictly linear.

---

## 7. Gotchas

- **`ans` must be `long`.** With `k = n` every subarray qualifies:
  `n(n+1)/2 = 2·10¹⁰`, ten times `Integer.MAX_VALUE`. Toolkit trap 3.
- **Values reach `10⁹`, so `int[value]` is impossible.** Either
  compress (as here) or accept a `HashMap<Integer,Integer>` and its
  boxing. Compression is the habit worth building — it is the same
  move you need for BITs and segment trees later.
- **`cnt[a[hi]]++ == 0` tests the value *before* the increment.**
  Writing `++cnt[a[hi]] == 1` is equivalent; writing
  `cnt[a[hi]]++ == 1` is a silent off-by-one on `distinct`.
- **Shrink on `>` not `>=`.** `distinct >= k` counts windows with at
  most `k − 1` distinct values — one whole category short.
- **Add `hi − lo + 1`, not `1`.** The commonest bug here is treating
  the window as the answer rather than as a certificate that
  `hi − lo + 1` windows are legal.
- **`Arrays.sort(int[])` is quicksort.** Shuffle first, per toolkit
  trap 4, or sort a `long[]`/boxed copy. A crafted anti-quicksort test
  turns `O(n log n)` into `O(n²)`.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can convert a window
  into a *count*. Most candidates can find the longest valid window;
  far fewer immediately say "and the number of valid windows ending
  here is `hi − lo + 1`". That sentence is the whole interview.
- **The follow-up they ask next.** "Now count subarrays with
  **exactly** `k` distinct values." The answer is
  `atMost(k) − atMost(k−1)` — run this identical function twice. That
  is LC 992, and this problem is literally its helper.
- **Where the pattern transfers.** LC 992, 340, 904, 1004, 424, 3 —
  every "at most / exactly, monotone predicate" question. Ask for the
  longest such window instead and it is the same loop with
  `max(hi − lo + 1)` in place of the sum. The tell is a constraint
  that survives shrinking; if it does not, a window is the wrong tool.
