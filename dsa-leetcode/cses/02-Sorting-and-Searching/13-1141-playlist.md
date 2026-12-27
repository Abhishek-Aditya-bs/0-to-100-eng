# 13. Playlist

> **CSES 1141** · [Task page](https://cses.fi/problemset/task/1141)
> **Difficulty** ★★★☆☆ · **Pattern** Sliding window, last-seen index
> **LeetCode cousin** Longest Substring Without Repeating Chars — LC 3
> **Harness** FastIO required

## 1. The problem

A radio station plays `n` songs, given as a list of song ids. Find the
length of the **longest contiguous stretch** of the playlist in which
no song is repeated.

**Input.** Line 1: the integer `n`. Line 2: `n` integers
`k₁ k₂ … kₙ`, the song ids in play order.

**Output.** One integer: the length of the longest unique stretch.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2 · 10⁵` |
| `kᵢ` | `1 ≤ kᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8
1 2 1 3 2 7 4 2

Output:
5
```

Indices 3–7 give `1 3 2 7 4` — five distinct songs, and unextendable:
index 8 replays `2`, and index 2 (also `2`) blocks the left.

## 2. What is really being asked

**It is LC 3 with `int` ids instead of characters.** The stretch must
be contiguous and duplicate-free, which is exactly "longest substring
without repeating characters" once you stop reading the word "song".

**The window is monotone, and that is why two pointers work.** If
`[l, r]` is all-distinct so is every stretch inside it, so each right
edge has a unique smallest valid left edge — and that left edge
**never moves backwards**. The two pointers therefore make at most
`2n` moves in total: `O(n)`, not `O(n²)`.

**The state is one number per song: where you last saw it.** When `r`
lands on a song last seen at index `p`, the left edge must sit at
`p + 1` or later. That is the whole algorithm. The Java twist: ids
reach `10⁹`, so you cannot index an array by id — either a `HashMap`
(toolkit trap 6, boxing in the hot loop) or **coordinate compression**
into `0 … n-1` with primitive arrays. The second is CSES-safe.

## 3. Brute force

**The honest first idea.** For each start `l`, walk right with a
`HashSet` and stop at the first repeat; keep the longest run.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ set operations
Java does ~10⁷ ops/s with a boxed HashSet in the loop
         ⇒  ~2000 s  ⇒  TLE (limit 1.00 s)
```

Note the budget line is `10⁷`, not `10⁸` — boxing costs an order of
magnitude on top of the quadratic blowup (toolkit §5). The fix is to
stop restarting the scan from every `l`, not to find a faster set.

## 4. Optimal approach

**The window picture,** on the sample `1 2 1 3 2 7 4 2`:

```
 idx :   0   1   2   3   4   5   6   7
 song:   1   2   1   3   2   7   4   2
                 ├───────────────┤
              left=2           r=6      length 5  ◀ best

 r = 7 plays song 2, last seen at idx 4, and 4 ≥ left
   ⇒ left must jump to 5; window becomes [5, 7], length 3
```

**The rule.**

```
if last[song] ≥ left :  left = last[song] + 1
last[song] = r
best = max(best, r - left + 1)
```

**Read it as:** if the song's previous appearance is still inside the
window, slide the left edge just past it; then record this appearance
and measure the window.

Here `left` is the window's first index, `last[s]` the most recent
index where song `s` played (or `-1`), and `r` the advancing right
edge.

**Why the `≥ left` guard matters.** Unconditionally assigning
`left = last[song] + 1` lets the left edge jump *backwards* to a stale
position and re-admit a duplicate. The guard makes `left` monotone,
and that monotonicity is what makes two pointers linear.

**Trace.**

```
┌────┬──────┬───────────────┬──────┬────────┬──────┐
│ r  │ song │ last[song]    │ left │ length │ best │
├────┼──────┼───────────────┼──────┼────────┼──────┤
│ 0  │  1   │  -1           │  0   │   1    │  1   │
│ 1  │  2   │  -1           │  0   │   2    │  2   │
│ 2  │  1   │   0  ≥ 0 → 1  │  1   │   2    │  2   │
│ 3  │  3   │  -1           │  1   │   3    │  3   │
│ 4  │  2   │   1  ≥ 1 → 2  │  2   │   3    │  3   │
│ 5  │  7   │  -1           │  2   │   4    │  4   │
│ 6  │  4   │  -1           │  2   │   5    │  5   │
│ 7  │  2   │   4  ≥ 2 → 5  │  5   │   3    │  5   │
└────┴──────┴───────────────┴──────┴────────┴──────┘
```

**The steps.** Compress the ids (sort a copy, dedupe, binary-search
each id to its rank in `0 … u-1`), set `last` to all `-1`, then sweep
`r` from `0` to `n-1` applying the three-line rule.

**Invariant.** After each iteration, `[left, r]` is the longest
duplicate-free window *ending at* `r`, and `best` is the best so far.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        // coordinate compression: ids reach 1e9, ranks fit in n
        int[] srt = a.clone();
        sort(srt);
        int u = 0;
        for (int i = 0; i < n; i++)
            if (i == 0 || srt[i] != srt[i - 1]) srt[u++] = srt[i];

        int[] last = new int[u];
        Arrays.fill(last, -1);
        int left = 0, best = 0;
        for (int r = 0; r < n; r++) {
            int v = Arrays.binarySearch(srt, 0, u, a[r]);
            if (last[v] >= left) left = last[v] + 1;  // shrink
            last[v] = r;
            if (r - left + 1 > best) best = r - left + 1;
        }
        io.println(best);
        io.flush();
    }

    // shuffle first: kills dual-pivot quicksort's worst case
    static void sort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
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

Swap the compression for `HashMap<Integer,Integer> last` and the code
is four lines shorter and the interview answer — but it boxes `2·10⁵`
keys inside the hot loop, which is toolkit trap 6.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Restart at every `l` | `O(n²)` | `O(n)` | ~2000 s — TLE |
| Window + HashMap | `O(n)` boxed | `O(n)` | Passes, tight |
| Compress + int[] | `O(n log n)` | `O(n)` | Accepted, ~3·10⁶ ops |

The compressed version is asymptotically worse (the sort) and
wall-clock faster. On CSES with Java that trade is routine.

## 7. Gotchas

- **Never let `left` move backwards.** The guard `last[v] >= left` is
  load-bearing: without it a stale `last` entry drags `left` back and
  re-admits a duplicate. Test on `1 2 1 2` (answer `2`).
- **You cannot index by song id.** `new int[1_000_000_001]` is 4 GB
  against a 512 MB limit. Compress, or use a map — there is no third
  option.
- **`Arrays.fill(last, -1)`, not `0`.** With zeros, song rank `0`
  looks like it played at index `0`, and any window starting at `0` is
  wrongly shrunk on its first repeat.
- **Shuffle before `Arrays.sort(int[])`** on the compression copy;
  dual-pivot quicksort has an adversarial worst case (toolkit trap 4).
  Lengths are bounded by `2·10⁵`, so this is a rare `long`-free file.

## 8. Interview angle

- **What is probed:** can you argue the two pointers are `O(n)`?
  `left` only ever increases, so across the whole run it advances at
  most `n` times. Say that and the complexity question is closed.
- **The follow-up, guaranteed:** "return the stretch, not its length."
  Record `left` whenever `best` improves; the answer is
  `[bestLeft, bestLeft + best - 1]`. No extra pass.
- **The second follow-up:** "at most `K` distinct songs instead of
  zero repeats." The rule becomes a count map plus a `while` that
  shrinks while the distinct count exceeds `K` — LC 340, same
  skeleton, different shrink condition.
- **Transfers to:** LC 3, LC 340 / 159, LC 1004 (Max Consecutive Ones
  III), LC 424 — the whole "longest window satisfying a monotone
  predicate" family runs this exact loop.
