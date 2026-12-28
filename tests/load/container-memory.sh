# Prints how much memory a container uses, one "name value" for each line, in KB except for the counts. scripts/load-test.sh
# runs it inside a container with "sh -s"; it uses nothing but the shell. A value that the system does not give is left out.
#
#   limit, now, highest       the container's limit, its memory now and the most it ever had, file cache included
#   anonymous, fileCache      its memory now in two parts: what the programs made themselves, and copies of files, which the
#                             system takes back whenever it needs the room
#   limitHits                 how often the container was at its limit and something had to be given back
#   swapNow, swapHighest      its memory on disk, now and at most (the highest only on newer systems)
#   memoryAndSwapHighest      the most of both together (only on older systems)
#   processNow, processHighest, processSwap   the same for its first program, here the Java process
#
# An argument is a folder to read instead of the root, for the test of the script.
root="${1:-}"

in_kb() { # name, file with one number of bytes
  if [ -r "$2" ] && read -r value <"$2"; then
    case "$value" in '' | *[!0-9]*) ;; *) echo "$1 $((value / 1024))" ;; esac
  fi
}

from_list() { # name, file with lines "word number", word, divisor
  if [ -r "$2" ]; then
    while read -r word value rest; do
      if [ "$word" = "$3" ]; then echo "$1 $((value / $4))"; fi
    done <"$2"
  fi
}

new="$root/sys/fs/cgroup"
old="$root/sys/fs/cgroup/memory"
if [ -r "$new/memory.current" ]; then
  in_kb limit "$new/memory.max"
  in_kb now "$new/memory.current"
  in_kb highest "$new/memory.peak"
  from_list anonymous "$new/memory.stat" anon 1024
  from_list fileCache "$new/memory.stat" file 1024
  from_list limitHits "$new/memory.events" max 1
  in_kb swapNow "$new/memory.swap.current"
  in_kb swapHighest "$new/memory.swap.peak"
else
  in_kb limit "$old/memory.limit_in_bytes"
  in_kb now "$old/memory.usage_in_bytes"
  in_kb highest "$old/memory.max_usage_in_bytes"
  from_list anonymous "$old/memory.stat" total_rss 1024
  from_list fileCache "$old/memory.stat" total_cache 1024
  if [ -r "$old/memory.failcnt" ] && read -r value <"$old/memory.failcnt"; then echo "limitHits $value"; fi
  from_list swapNow "$old/memory.stat" total_swap 1024
  in_kb memoryAndSwapHighest "$old/memory.memsw.max_usage_in_bytes"
fi
from_list processNow "$root/proc/1/status" VmRSS: 1
from_list processHighest "$root/proc/1/status" VmHWM: 1
from_list processSwap "$root/proc/1/status" VmSwap: 1
