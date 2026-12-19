/*
 * Minimal Windows ARM64 console fixture for the Phase 4 runtime gate.
 * It only writes to stdout and exits. CI compiles and inspects it; running it
 * under Wine on a physical Android device is a separate, deliberate test.
 */
#include <stdio.h>

int main(void)
{
    printf("DirectRun Windows ARM64 console test\n");
    return 0;
}
