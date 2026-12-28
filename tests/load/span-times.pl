# Reads the traces of one correlation ID from Jaeger (OTLP JSON, standard input) and prints one line for each span: when
# it started and how long it took, in milliseconds, its service and its name. For scripts/load-test.sh, which keeps them
# for a search that failed. The span ignav.call of the adapter is the time of the stand-in.
use strict;
use warnings;
use JSON::PP;

local $/;
my $traces = eval { decode_json(<STDIN>) } or exit 1;
my @spans;
for my $resource (@{ ($traces->{result} // $traces)->{resourceSpans} // [] }) {
  my ($service) = map { $_->{value}{stringValue} } grep { $_->{key} eq 'service.name' }
    @{ $resource->{resource}{attributes} // [] };
  for my $scope (@{ $resource->{scopeSpans} // [] }) {
    push @spans, map { { %$_, service => $service // '?' } } @{ $scope->{spans} // [] };
  }
}
@spans = sort { $a->{startTimeUnixNano} <=> $b->{startTimeUnixNano} } @spans;
my %kind = (2 => 'server', 3 => 'client');
for my $span (@spans) {
  printf "%8.0f ms  +%6.0f ms  %-16s %-7s %s\n",
    ($span->{startTimeUnixNano} - $spans[0]{startTimeUnixNano}) / 1e6,
    ($span->{endTimeUnixNano} - $span->{startTimeUnixNano}) / 1e6,
    $span->{service}, $kind{ $span->{kind} // 0 } // '', $span->{name} // '';
}
