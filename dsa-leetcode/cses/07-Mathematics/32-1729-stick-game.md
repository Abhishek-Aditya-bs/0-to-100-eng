# 32. Stick Game

> **CSES 1729** · [Task page](https://cses.fi/problemset/task/1729)
> **Difficulty** ★★☆☆☆ · **Pattern** Win/lose DP by backward induction
> **LeetCode cousin** Stone Game IV (LC 1510) — same DP, `P` = squares
> **Harness** Input is tiny; the **output** is what needs care

## 1. The problem

One heap. Two players alternate. A fixed set
`P = {p₁, …, p_k}` says how many sticks a move may remove. Whoever
removes the last stick wins. For **every** heap size `1, 2, …, n`,
say whether the player to move wins or loses under optimal play.

**Input.** Line 1: `n` and `k`. Line 2: the `k` distinct allowed
removals `p₁ … p_k`; one of them is guaranteed to be `1`.

**Output.** One string of `n` characters. Character `i` is `W` if a
heap of `i` sticks is a winning position for the player to move, and
`L` if it is losing.

| Quantity | Range |
|---|---|
| `n` (largest heap) | `1 ≤ n ≤ 10⁶` |
| `k` (move types) | `1 ≤ k ≤ 100` |
| `pᵢ` (one move) | `1 ≤ pᵢ ≤ n`, distinct, `1 ∈ P` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
10 3
1 3 4

Output:
WLWWWWLWLW
```

Heap 2 is `L`: the only legal move is to take 1, leaving heap 1, from
which the opponent takes the last stick. Heap 7 is `L` for the same
reason one level up — all three of its moves hand back a `W`.

## 2. What is really being asked

**This is a reachability question on a DAG, wearing a game costume.**
Build a graph whose nodes are `0, 1, …, n` with an edge `i → i−p` for
every `p ∈ P`. Node `0` is terminal. Label each node `W` or `L` by
backward induction from `0`. Nothing about "strategy" ever appears.

**The two rules are duals of each other.** A position is `W` if **at
least one** move reaches an `L`; it is `L` if **every** move reaches a
`W`. That asymmetry — exists versus for-all — is the entire theory of
impartial games under normal play, and it is why the recurrence is an
`OR` of negations rather than a sum or a max.

**The base case carries the whole meaning.** `win[0] = false`. A
player facing an empty heap cannot move, which means the opponent just
took the last stick and already won. Get this one cell wrong and every
character of the output flips.

**Sprague–Grundy is lurking but not needed yet.** The full theory
assigns each position a *Grundy number*
`G(i) = mex{ G(i−p) : p ∈ P, p ≤ i }`, and `W ⇔ G ≠ 0`. Here the game
starts as one heap, so the single bit `G = 0?` is enough. Files 33–37
are where the number itself starts to matter.

## 3. Brute force

Recurse. `canWin(i)` tries every `p ∈ P` and returns true if some
`canWin(i − p)` is false. No memo, because you have not thought about
it yet.

**Cost.** Time `O(k^n)`, space `O(n)` stack.

```
k = 3, n = 60  ⇒  3⁶⁰ ≈ 4·10²⁸ calls
Java does ~10⁸ calls/s  ⇒  ~10¹³ years
```

It dies around `n = 40` even before the recursion depth becomes a
problem — and at `n = 10⁶` the plain recursion would blow the JVM's
512 kB stack anyway (00-Java-Toolkit.md §4.3, trap 5) long before it
ran out of time.

The fix is not cleverness, it is **memoisation** — and once you memoise
a function whose argument only ever decreases, you may as well fill the
table forward in a loop and drop the recursion entirely. That is the
optimal solution.

## 4. Optimal approach

**Step 1 — the recurrence.**

```
win[0] = false
win[i] = OR over p ∈ P with p ≤ i  of  ( NOT win[i − p] )
```

**Read it as:** I win from `i` exactly when I can hand my opponent a
position from which *they* lose.

- `win[i]` — true when the player **about to move** on a heap of `i`
  sticks wins with correct play
- `p ≤ i` — you cannot remove more sticks than the heap holds

**Step 2 — fill it forward and watch the sample form.** With
`P = {1, 3, 4}`:

```
  i      0  1  2  3  4  5  6  7  8  9 10
  ──────────────────────────────────────
 i−1     ·  L  W  L  W  W  W  W  L  W  L
 i−3     ·  ·  ·  L  W  L  W  W  W  W  L
 i−4     ·  ·  ·  ·  L  W  L  W  W  W  W
  ──────────────────────────────────────
 win[i]  L  W  L  W  W  W  W  L  W  L  W
```

**Read it as:** each of the three middle rows is the verdict of one
successor. A column is `W` when *any* of its successors is `L`, and
`L` only when the whole column is `W`.

**Step 3 — the two interesting columns, out loud.**

```
  i = 7 :  7−1 → 6 (W)
           7−3 → 4 (W)
           7−4 → 3 (W)     every move gifts a W  ⇒  7 is L

  i = 8 :  8−1 → 7 (L)     one is enough          ⇒  8 is W
```

**Step 4 — sort `P` ascending.** Two wins from one line. You may
`break` the inner loop the moment `pⱼ > i` instead of testing every
element, and the successors you touch first (`i−1`, `i−3`, …) are the
ones still hot in L1 cache. At `n·k = 10⁸` worst-case probes on a
1.00 s limit, that constant is not optional decoration.

**Invariant.** When the loop reaches index `i`, every entry
`win[0 … i−1]` already holds its final, correct verdict — so the inner
loop never reads an undecided cell. That is the whole justification
for replacing recursion with a forward sweep.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int k = io.nextInt();
        int[] p = new int[k];
        for (int i = 0; i < k; i++) p[i] = io.nextInt();
        Arrays.sort(p);           // lets the inner loop break early

        boolean[] win = new boolean[n + 1];   // win[0] = false
        for (int i = 1; i <= n; i++) {
            for (int j = 0; j < k && p[j] <= i; j++) {
                if (!win[i - p[j]]) { win[i] = true; break; }
            }
        }

        // one buffer, one syscall — never print per character
        byte[] out = new byte[n + 1];
        for (int i = 1; i <= n; i++) {
            out[i - 1] = win[i] ? (byte) 'W' : (byte) 'L';
        }
        out[n] = '\n';
        System.out.write(out, 0, out.length);
        System.out.flush();
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Recursion, no memo | `O(kⁿ)` | `O(n)` stack | dies at `n ≈ 40` |
| Memoised recursion | `O(n·k)` | `O(n)` stack | stack overflow |
| Forward DP | `O(n·k)` | `O(n)` bytes | `≤10⁸` probes — AC |

Worst case `n·k = 10⁸` byte reads out of a 1 MB array that lives in L2.
With the `break` the real count is far lower, because `1 ∈ P` means
most positions are decided by their very first successor.

## 7. Gotchas

- **`win[0] = false` is the load-bearing line.** "No sticks left" means
  the previous player took the last one and won. Seed it `true` and
  the output is the exact complement of the right answer — which looks
  plausible enough to waste ten minutes on.
- **Never `print` inside the output loop** (trap 2). At `n = 10⁶` a
  per-character `System.out.print` is roughly a million syscalls and a
  guaranteed TLE even though the DP finished in 0.05 s.
- **Print `n` characters, not `n+1`.** Index `0` is a real DP cell but
  it is not part of the answer; the string starts at heap size 1.
- **`p ≤ i` must be checked.** `pᵢ` can be as large as `n`, so on small
  heaps most moves are illegal. Sorting and breaking handles it; an
  unsorted loop needs an explicit guard or it reads `win[-3]`.
- **Use `boolean[]`, not `Boolean[]` or `HashSet`** (traps 4 and 6).
  `boolean[10⁶]` is one byte per entry, 1 MB, contiguous. The boxed
  version is ~16 MB of pointer chasing and turns `10⁸` probes into a
  TLE on its own.
- **Do not assume `P` arrives sorted.** The statement promises
  distinct and promises `1 ∈ P`, nothing more.

## 8. Interview angle

- The probe is whether you can state the rule crisply: **"a position is
  losing iff every move leads to a winning position."** Say that, write
  the one-line recurrence, and the coding is mechanical. Candidates who
  start reasoning about "strategies" instead of positions lose the
  round here.
- The immediate follow-up is **"now there are several heaps."** One bit
  per position is no longer enough — you need the Grundy number
  `G(i) = mex{ G(i−p) }` and the XOR of the heaps' Grundy values. That
  is exactly file 33 onward.
- The nastier follow-up is **"`n = 10¹⁸`, `max(P) = 20`."** The verdict
  sequence is **eventually periodic**: the next character depends only
  on the last `max(P)` characters, so there are at most `2^max(P)`
  distinct windows and a repeat forces a cycle. On this very sample the
  `L` positions are exactly `i ≡ 0` or `2 (mod 7)` — check `0, 2, 7,
  9`. Find the period, then index into it.
- Transfers to LC 1510 (Stone Game IV), LC 292 (Nim Game) and LC 464
  (Can I Win) — all the same backward induction, only the move set and
  the state encoding change.
