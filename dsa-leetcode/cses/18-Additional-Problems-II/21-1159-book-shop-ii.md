# 21. Book Shop II

> **CSES 1159** · [Task page](https://cses.fi/problemset/task/1159)
> **Difficulty** ★★★☆☆ · **Pattern** Bounded knapsack via binary splitting
> **LeetCode cousin** Coin Change II (518) with a per-coin supply cap
> **Harness** BufferedReader is fine — 301 numbers in, one number out

---

## 1. The problem

A shop sells `n` books. Book `i` costs `h_i`, has `s_i` pages, and the
shop holds `k_i` copies of it. You have `x` euros. Buying the same book
more than once is allowed, up to `k_i` times. Maximise the total pages.

**Input** — line 1: `n` and `x`. Line 2: prices `h_1 … h_n`. Line 3:
pages `s_1 … s_n`. Line 4: copy counts `k_1 … k_n`.

**Output** — one integer: the maximum number of pages.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 100` |
| `x` | `1 ≤ x ≤ 10⁵` |
| `h_i`, `s_i`, `k_i` | `1 ≤ · ≤ 1000` |
| Time limit | 1.00 s |

**Example**

```
Input             Output
3 10              28
2 6 3
8 5 4
3 5 2
```

Buy three copies of book 1 (cost `6`, pages `24`) and one copy of
book 3 (cost `3`, pages `4`). Total cost `9 ≤ 10`, total pages `28`.
Nothing reaches 29: book 2 is priced badly and a fourth copy of book 1
does not exist.

---

## 2. What is really being asked

**Classify it first: bounded knapsack.** Three knapsack flavours exist
and the whole problem is knowing which one you are holding.

| Flavour | Supply per item | Inner loop |
|---|---|---|
| 0/1 | one | `j` descending |
| Unbounded | infinite | `j` ascending |
| **Bounded** | `k_i` | neither, directly |

**Why "neither".** Sweeping `j` ascending lets the same book be taken
an unlimited number of times — it would happily buy 5000 copies of a
cheap book. Sweeping descending allows exactly one copy. There is no
sweep direction that means "at most `k_i`", so bounded knapsack needs a
structural trick rather than a loop-order trick.

**The trick, named: binary splitting.** Replace "book `i`, up to `k_i`
copies" by a small bundle of **0/1** items whose sizes are
`1, 2, 4, 8, …` copies plus one remainder. Then run the ordinary 0/1
knapsack you already know. The counting argument that this is lossless
is section 4 — it is the only idea in the problem, and it is worth
being able to reproduce in ten seconds at a whiteboard.

**Budget check before writing anything.** `x = 10⁵` and the number of
split items is about `n · log₂(k_max) = 100 · 10 = 1000`, so the DP is
`10⁸` array touches — right at Java's one-second ceiling, but the inner
loop is two array reads and a compare, which is exactly the shape Java
runs at full speed.

---

## 3. Brute force

**The honest first idea.** Bounded knapsack is 0/1 knapsack once you
make the copies explicit: push `k_i` identical items for each book and
run the standard descending sweep.

```java
for (int i = 0; i < n; i++)
    for (int c = 0; c < k[i]; c++)          // one item per copy
        for (int j = x; j >= h[i]; j--)
            dp[j] = Math.max(dp[j], dp[j - h[i]] + s[i]);
```

**Cost.** Time `O(x · Σ k_i)`, space `O(x)`.

```
Σ k_i  ≤  100 · 1000  =  10⁵ items
each item sweeps up to x = 10⁵ budget slots
10⁵ · 10⁵ = 10¹⁰ updates
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the DP is already the right idea, the expansion into
individual copies is what kills it — `10⁵` items where `~10³` would do.

**The other natural idea is worse.** A 2-D DP `dp[i][j]` that tries
every copy count `t = 0 … k_i` at each state costs
`O(n · x · k_max) = 100 · 10⁵ · 1000 = 10¹⁰` too, with a bigger table.
Same wall, more memory.

---

## 4. Optimal approach

**The splitting.** For a book with `k` copies, pick the largest `m` with
`2^m − 1 ≤ k`, emit bundles of `1, 2, 4, …, 2^{m−1}` copies, then one
final bundle holding the remainder `r = k − (2^m − 1)`.

```
 k = 13 copies

   bundles :   1     2     4     6          (6 = 13 − 7)
               │     │     │     │
   t = 0  →    ·     ·     ·     ·
   t = 5  →    1  +  4                      binary rep of 5
   t = 7  →    1  +  2  +  4                binary rep of 7
   t = 11 →    1  +  4  +  6                r first, then 5 → 1+4
   t = 13 →    1  +  2  +  4  +  6
```

**Why every `t ∈ [0, k]` is reachable, exactly once in effect.**

- If `t ≤ 2^m − 1`, write `t` in binary: the bits pick out bundles from
  `1, 2, …, 2^{m−1}`, which is precisely what binary representation
  guarantees.
- If `t > 2^m − 1`, take the remainder bundle `r` first. What is left,
  `t − r`, is at most `k − r = 2^m − 1`, so the previous case covers it.
- No subset can exceed `k`, because the bundle sizes sum to exactly `k`.

**Read it as:** `log₂(k)` bundles encode every purchase count from `0`
to `k` and nothing outside it — so a 0/1 knapsack over the bundles is
an exact bounded knapsack over the books.

**The DP, unchanged from 0/1.**

```
 dp[j] = most pages obtainable spending at most j euros

 for each bundle (price p, pages v):
     j =  x   x−1   x−2   …   p        ← descending
          ▼    ▼     ▼        ▼
     dp[j] = max( dp[j] , dp[j−p] + v )
```

**Read it as:** sweeping the budget downwards means `dp[j−p]` has not
yet seen this bundle in this pass, so each bundle is used at most once.

- `dp` is initialised to all zeros: spending nothing buys nothing, and
  every budget is achievable by under-spending, so no `−∞` states are
  needed and the final answer is just `dp[x]`.

**The steps.**

1. Read the three arrays.
2. For each book, walk `c = 1, 2, 4, …` while copies remain, taking
   `take = min(c, remaining)` per bundle.
3. Skip a bundle whose price exceeds `x` — but keep splitting, do not
   break: the remainder bundle can be *cheaper* than the bundle before
   it (`k = 9` splits as `1, 2, 4, 2`).
4. Run the descending 0/1 update for every bundle. Print `dp[x]`.

**Invariant.** After processing books `1 … i`, `dp[j]` is the best page
count buyable with budget `j` using only those books, respecting their
copy limits.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int x = Integer.parseInt(st.nextToken());

        int[] h = readRow(br, n);
        int[] s = readRow(br, n);
        int[] k = readRow(br, n);

        // dp[j] = best pages with budget j; max 10^8, fits an int
        int[] dp = new int[x + 1];

        for (int i = 0; i < n; i++) {
            int rem = k[i];
            for (int c = 1; rem > 0; c <<= 1) {
                int take = Math.min(c, rem);
                rem -= take;
                int price = take * h[i];
                int pages = take * s[i];
                if (price > x) continue;   // not break: see gotchas
                for (int j = x; j >= price; j--) {
                    int cand = dp[j - price] + pages;
                    if (cand > dp[j]) dp[j] = cand;
                }
            }
        }
        System.out.println(dp[x]);
    }

    static int[] readRow(BufferedReader br, int n)
            throws IOException {
        int[] a = new int[n];
        StringTokenizer st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++)
            a[i] = Integer.parseInt(st.nextToken());
        return a;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max input |
|---|---|---|---|
| One item per copy | `O(x · Σk_i)` | `O(x)` | `10¹⁰`, ~100 s, TLE |
| 2-D DP over copy counts | `O(n·x·k)` | `O(n·x)` | `10¹⁰` + 40 MB, TLE |
| Binary splitting | `O(x·n·log k)` | `O(x)` | `10⁸`, ~0.2 s, AC |
| Monotonic-deque DP | `O(n · x)` | `O(x)` | `10⁷`, ~0.05 s, AC |

---

## 7. Gotchas

- **`continue`, not `break`, when `price > x`.** Bundle prices are not
  monotonic: `k = 9` splits into `1, 2, 4, 2`, so a bundle that is too
  expensive can be followed by an affordable one. Breaking silently
  drops the remainder and gives a too-small answer on a test you will
  struggle to find by hand.
- **Descending `j`.** One accidental ascending loop turns this into
  unbounded knapsack: the answer comes out too large, and only on tests
  where buying more than `k_i` copies is profitable.
- **`take = min(c, rem)` and `rem -= take`.** Writing `c` where `take`
  belongs overcounts the last bundle and lets you buy more copies than
  exist.
- **`int` is genuinely safe here.** Upper bound on pages is
  `Σ k_i · s_i ≤ 10⁵ · 1000 = 10⁸`, comfortably under `2.1·10⁹`. This is
  one of the rare CSES DPs where toolkit trap 3 does not bite — but
  check the arithmetic rather than assuming it.
- **`dp[x]`, not `max(dp)`.** They are equal because `dp` is
  non-decreasing in `j`, but relying on that without noticing it is how
  the same code fails on a variant with mandatory exact spend.

---

## 8. Interview angle

- **The probe.** "Coin Change, but you only have 3 of this coin and 7 of
  that one." The interviewer is checking whether you know that bounded
  knapsack is its own flavour, not a tweak of the loop direction.
  Answering *"binary splitting into `log k` 0/1 items"* is the expected
  move.
- **The follow-up: can you get `O(n · x)`?** Yes. Fix a book of price
  `h`; group budgets by residue `j mod h`. Along one residue class the
  recurrence is `dp[j] = max over the last k entries of
  (dp[j − t·h] − t·s) + (j/h)·s`, a fixed-width sliding-window maximum —
  a monotonic deque does it in `O(1)` amortised per state. Knowing that
  this exists, and that `10⁸` is close enough to the limit to make it
  worth mentioning, is the senior-level answer.
- **The other follow-up.** "What if `x` were `10⁹`?" Then no
  budget-indexed DP survives and the problem changes species — you would
  be doing meet-in-the-middle or a value-indexed DP instead.
- **Transfers to.** Coin Change II (518), Partition Equal Subset Sum
  (416), and every "limited supply" variant of a resource-allocation DP.
