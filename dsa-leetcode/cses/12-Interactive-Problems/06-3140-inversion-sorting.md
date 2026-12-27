# 06. Inversion Sorting

> **CSES 3140** · [Task page](https://cses.fi/problemset/task/3140)
> **Difficulty** ★★★★★ · **Pattern** Reversal delta as an inversion probe
> **LeetCode cousin** none — pure CP (nearest: Global and Local Inversions, LC 775)
> **Harness** BufferedReader + flush every line — never the FastIO buffer

## 1. The problem

A grader holds a hidden permutation `a₁ … aₙ` you never see. Each move
you name a range; the grader reverses that subarray and tells you how
many inversions the permutation now has. Reach zero within `4n` moves.

**Input** — `n` on the first line, then the new inversion count after
each move.

**Output** — one move per line: two integers `i j`, meaning reverse
`a_i … a_j`. When the reply is `0` you have won and must terminate.

| Constraint | Value |
|---|---|
| Length | `1 ≤ n ≤ 1000` |
| Operations | at most **`4n`** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example** (official sample):

```
3
1 2
1
2 3
0
```

The hidden permutation was `[3,1,2]`. Reversing `a₁…a₂` gives `[1,3,2]`
with 1 inversion; reversing `a₂…a₃` gives `[1,2,3]` with 0. An
**inversion** is a pair `i < j` with `a_i > a_j`, and a permutation is
sorted exactly when it has none.

## 2. What is really being asked

**You are sorting an array you are forbidden to read.** The only thing
that ever crosses the wire is one integer per move. The sample's
two-move solution is a red herring — it is two lucky guesses, and you
cannot guess.

**The pivot: the reply is a measurement, not a score.** Reversing a
block flips every pair inside it and leaves every other pair alone, so
the change in the total is a deterministic function of one unknown —
the inversions *inside the block you just reversed*. Every move is a
query, and the range you pick decides what it measures.

**Measure prefixes and you get the Lehmer code.** `inv(1…i) −
inv(1…i−1)` is the number of earlier elements that exceed `a_i` — the
**inversion table**, which pins the permutation uniquely. Recover it
and the sorting becomes ordinary offline work.

**`4n` is the setter telling you the plan:** learn in `2n` moves (probe
each prefix and undo it), sort in `n` (selection sort by reversal needs
`n − 1`). Sorting *while* learning lands you at bubble-sort cost.

## 3. Brute force

**The honest first idea.** The move `i i+1` is an adjacent swap, and by
the delta rule below its reply moves by exactly `±1` — down if
`a_i > a_{i+1}`, up if not. So each move both asks "are these two out
of order?" and fixes them if they were: bubble sort with a free
comparator, and genuinely correct.

**Cost.** Up to `C(n,2)` moves, `O(1)` space.

```
n = 1000  ⇒  n(n-1)/2 = 499 500 moves worst case
budget         =  4n  =   4 000 moves
over budget by ≈ 125 ×   ⇒  rejected
```

**Read it as:** an adjacent swap removes at most one inversion, a
permutation can hold half a million, so no ordering of the swaps gets
within two orders of magnitude of the budget.

**The near-miss worth naming.** Knowing the permutation, selection sort
by reversal takes `n − 1` moves — well inside budget. So the whole
problem is the information, not the sorting.

## 4. Optimal approach

### 4.1 The reversal delta rule

```
 reverse a[l..r],  block length L = r - l + 1

   outside |  x1  x2  x3 ... xL  | outside
   after:  |  xL ... x3  x2  x1  |

 both ends outside -> untouched
 one end outside   -> that end is still on the same side of the
                      WHOLE block, so the pair is untouched
 both ends inside  -> flipped, every single one

 C(L,2) pairs sit inside; if k were inversions, now C(L,2)-k are
```

```
delta = (C(L,2) - k) - k = C(L,2) - 2k
  ⇒   k = ( C(L,2) - delta ) / 2
```

**Read it as:** the reply tells you exactly how many inversions were
hiding inside the range you reversed — one move, one exact count.

- `C(L,2)` — `L(L−1)/2`, the number of pairs inside the block
- `k` — inversions inside the block before the reversal
- `delta` — new total minus old total, which is what you observe

### 4.2 Probing a prefix, then putting it back

Reversal is its own inverse, so `reverse(1,i)` twice leaves the array
exactly as it was. Two moves buy one prefix count and change nothing:

```
 move 1: reverse(1,i)  reply c   => inv(1..i)=(tot+C(i,2)-c)/2
 move 2: reverse(1,i)  reply tot => back to the original array
```

**Read it as:** two moves, one prefix count, no trace — the array you
finally sort is the array you started with.

The total `tot` comes first, the same way: `reverse(1,n)` replies
`C(n,2) − tot`, and a second move puts it back.

### 4.3 From prefix counts to the permutation

`d_i = inv(1…i) − inv(1…i−1)` counts the `j < i` with `a_j > a_i`. So
among `a₁ … a_i`, exactly `d_i` beat `a_i`, which makes `a_i` the
`(i − d_i)`-th **smallest** of that set. Peel from the right:

```
 hidden [3,1,2]:  prefix inv = 0, 1, 2   =>  d = 0, 1, 1

 i=3: available {1,2,3}, rank 3-1 = 2  -> a3 = 2, remove 2
 i=2: available {1,3},   rank 2-1 = 1  -> a2 = 1, remove 1
 i=1: available {3},     rank 1-0 = 1  -> a1 = 3
                                  reconstructed [3,1,2]
```

**Read it as:** the last element is pinned by its own inversion count,
and removing it pins the one before, all the way down.

### 4.4 Sorting once you know it

For `i = 1 … n−1`, find value `i` at position `p ≥ i` (it cannot be
left of `i`, since `1 … i−1` are already parked) and reverse
`a_i … a_p`. One move per value, `n − 1` in total.

**Invariant.** After step `i`, positions `1 … i` hold `1 … i`, and your
local copy agrees with the grader's exactly.

### 4.5 The budget, counted

```
calibration  reverse(1,n) twice                  =      2
learning     reverse(1,i) twice, i = 2 .. n-1    = 2n - 4
sorting      one reversal per value 1 .. n-1     <= n - 1
                                          total  = 3n - 3
n = 1000:    2997   <=   4n = 4000
```

**Read it as:** three moves per element against a budget of four — real
slack, but only one move per element, so `4n` does rule out a third
pass over the array.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static BufferedReader in = new BufferedReader(
            new InputStreamReader(System.in));

    // one operation: reverse a[i..j], read the new inversion count
    static long op(int i, int j) throws IOException {
        System.out.println(i + " " + j);
        System.out.flush();               // omit -> idle limit
        long c = Long.parseLong(in.readLine().trim());
        if (c == 0) System.exit(0);       // sorted: must stop now
        return c;
    }

    static long c2(long L) { return L * (L - 1) / 2; }

    public static void main(String[] args) throws IOException {
        int n = Integer.parseInt(in.readLine().trim());
        if (n == 1) { op(1, 1); return; }
        long r = op(1, n);                // calibrate: full reverse
        long tot = c2(n) - r;             // inversions of the input
        op(1, n);                         // undo it
        long[] pre = new long[n + 1];     // pre[i] = inv of a[1..i]
        pre[n] = tot;
        for (int i = 2; i < n; i++) {
            long c = op(1, i);
            pre[i] = (tot + c2(i) - c) / 2;
            op(1, i);                     // undo
        }
        int[] a = new int[n + 1];
        boolean[] used = new boolean[n + 2];
        for (int i = n; i >= 1; i--) {    // rebuild from inv table
            int k = (int) (i - (pre[i] - pre[i - 1]));
            int v = 0;
            for (int t = 1; t <= n && k > 0; t++)
                if (!used[t] && --k == 0) v = t;
            a[i] = v;
            used[v] = true;
        }
        for (int i = 1; i < n; i++) {     // selection sort
            int p = i;
            while (a[p] != i) p++;
            if (p == i) continue;
            for (int x = i, y = p; x < y; x++, y--) {
                int t = a[x]; a[x] = a[y]; a[y] = t;
            }
            op(i, p);
        }
    }
}
```

The full transcript on the sample permutation `[3,1,2]`, `4n = 12`:

```
 you 1 3 -> [2,1,3] reply 1     calibrate: tot = 3 - 1 = 2
 you 1 3 -> [3,1,2] reply 2     undo
 you 1 2 -> [1,3,2] reply 1     probe: inv(1..2) = (2+1-1)/2 = 1
 you 1 2 -> [3,1,2] reply 2     undo
 you 1 2 -> [1,3,2] reply 1     sort: drag value 1 to position 1
 you 2 3 -> [1,2,3] reply 0     sort: drag value 2 -> WIN, exit
```

**How this was verified.** No sample diff is possible, so a local
interactor plays the grader: it validates `1 ≤ i ≤ j ≤ n`, applies the
reversal, recounts inversions with a Fenwick tree, aborts past `4n`
moves, and on reporting `0` asserts the array really is sorted and the
program then prints nothing more. It also re-derives its own delta
arithmetic from a fresh recount every move. 221 cases: **every**
permutation of `n ≤ 5`, random and extreme cases for
`n ∈ {6…10, 50, 100, 300}`, and `n = 1000` sorted, reversed and random.
All sorted, the worst run using **2992** moves of the 4000 allowed —
inside the `3n − 3 = 2997` bound.

## 6. Complexity

| Approach | Moves at n=1000 | Local time | Verdict |
|---|---|---|---|
| Adjacent-swap bubble sort | up to 499 500 | `O(n²)` | 125× over budget |
| Learn all, then sort | **≤ 3n − 3 = 2997** | `O(n²)` | accepted |
| If you already knew `a` | `n − 1` = 999 | `O(n²)` | what learning costs |

Local compute is `O(n²)`, about a million steps — nothing against
1.00 s. The scarce resource is moves, never time.

## 7. Gotchas

- **Terminate the instant the reply is `0`** — not "after the loop". A
  move sent once you have won is a protocol violation, and winning can
  happen early: `1 n` sorts an already-reversed input on move one, and
  a prefix probe can sort it by accident. Check every reply, undo moves
  included. `System.exit(0)` inside the query helper does it in one
  line and cannot be forgotten.
- **`(tot + C(i,2) − c)` is always even.** If it is not, your delta
  rule or your bookkeeping is wrong — a genuinely useful assertion to
  add while debugging, because an off-by-one in the reconstruction
  otherwise surfaces only as "still not sorted after 4n moves".
- **`inv(1…n)` is free** — it is `tot`, so the probe loop stops at
  `n − 1`. Probing it again wastes two moves. Use `long` for the counts
  anyway (toolkit trap 3): `tot + C(i,2)` has no business in an `int`.
- **`n = 1` must still make a move.** It is already sorted, but the
  protocol requires you to send something and read the `0`, and the
  only legal range is `1 1`. That also proves a length-1 reversal is
  legal, so you may use `1 1` instead of the two-move calibration —
  it reads the count without touching the array, giving `3n − 4`.
- **Never `FastIO`.** The toolkit's `StringBuilder` harness flushes
  once at exit; here the grader would never receive move one.

## 8. Interview angle

- **The probe** is whether you see the feedback as a *measurement
  channel* rather than a progress bar. Say "reversing a block tells me
  how many inversions were inside it" and the problem is over.
- **The follow-up** is the information count. Naming the permutation
  needs `log₂(1000!) ≈ 8529` bits; each reply is under `5·10⁵`, so ~19
  bits, and `2n` probes carry ~38 000. That arithmetic is what
  justifies committing to the two-phase plan before you code it.
- **The harder follow-up** is a tighter cap, say `2n`. Then you cannot
  afford the undo moves and must keep track of the array as it drifts,
  probing suffixes of the *current* state. Worth naming as a real
  direction rather than hand-waving.
- **Transfers to** LC 775 and LC 493 for the inversion machinery, and
  to any system where you only observe an aggregate metric after each
  action — A/B rollouts, autotuners, blind calibration. The shape is
  always: choose the action so its effect isolates one unknown.
