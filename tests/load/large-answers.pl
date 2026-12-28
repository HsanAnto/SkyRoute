# Prints one WireMock mapping with a large answer, for scripts/load-test.sh, which adds it to a running stand-in.
#
#   perl tests/load/large-answers.pl <ignav|serpapi|skyroute-air> <stored|largest>
#
# stored   EZE to USH, one way: 200 offers that make about 0.5 MB for each site, so that the result can be stored.
# largest  EZE to MVD, round trip: 200 offers. SerpApi and SkyRoute Air answer 1.8 to 2 MB, just under the limit of
#          search-service. Ignav answers the most its adapter keeps: booking codes of 2,048 characters, names of 60 and 4
#          flights in each direction.
#
# The size is in fields that search-service keeps. The first 20 flights are sold by Ignav and SerpApi. All prices and
# addresses are invented.
use strict;
use warnings;
use JSON::PP;

my ($site, $kind) = @ARGV;
my %name = (ignav => 'IGNAV', serpapi => 'SERPAPI', 'skyroute-air' => 'SKYROUTE_AIR');
die "usage: large-answers.pl <ignav|serpapi|skyroute-air> <stored|largest>\n"
  unless $site && $name{$site} && $kind && $kind =~ /^(stored|largest)$/;

my $largest = $kind eq 'largest';
my $destination = $largest ? 'MVD' : 'USH';
my $flights = $largest ? 4 : 1;
my $offers = 200;
my $shared = 20;
# Two names in each flight. In the largest answer they have to be longer than the 60 characters that Ignav's adapter
# keeps, because the other two fields have a limit of their own.
my $name_length = !$largest ? 12 : $site eq 'ignav' ? 60 : 210;
my $text_length = $largest ? 2048 : 2000;

sub fill { my ($start, $length) = @_; return substr($start . 'abcdefghijklmnopqrstuvwxyz0123456789' x 60, 0, $length) }

# The flights of one direction: an hour apart, with a number that belongs to this offer.
sub direction {
  my ($offer, $from, $to, $date, $first_number) = @_;
  my $own = $site eq 'skyroute-air' ? 'SR' : $site eq 'serpapi' && $offer >= $shared ? 'UX' : 'IB';
  my @stops = ($from, ('SCL', 'LIM', 'GRU')[0 .. $flights - 2], $to);
  return map {
    { carrier => $own, number => $first_number + $offer * 4 + $_, from => $stops[$_], to => $stops[$_ + 1],
      departure => sprintf('%sT%02d:%02d', $date, 6 + 3 * $_, $offer % 60),
      arrival => sprintf('%sT%02d:%02d', $date, 8 + 3 * $_, $offer % 60) }
  } 0 .. $flights - 1;
}

sub slice {
  my @flights = @_;
  return {
    origin => $flights[0]{from}, destination => $flights[-1]{to}, durationMinutes => 180 * @flights,
    stops => $#flights,
    segments => [map { {
      carrier => $_->{carrier}, carrierName => fill('Invented airline ', $name_length),
      flightNumber => "$_->{carrier}$_->{number}", origin => $_->{from}, destination => $_->{to},
      departure => $_->{departure}, arrival => $_->{arrival}, aircraft => fill('Invented aircraft ', $name_length),
    } } @flights],
  };
}

sub leg {
  my @flights = @_;
  return {
    carrier => 'Invented airline', duration_minutes => 180 * @flights,
    segments => [map { {
      marketing_carrier_code => $_->{carrier}, marketing_carrier_name => fill('Invented airline ', $name_length),
      flight_number => "$_->{number}", operating_carrier_code => $_->{carrier},
      operating_carrier_name => 'Invented airline',
      departure_airport => $_->{from}, departure_time_local => "$_->{departure}:00",
      departure_timezone => 'America/Argentina/Buenos_Aires', departure_time_utc => "$_->{departure}:00Z",
      arrival_airport => $_->{to}, arrival_time_local => "$_->{arrival}:00",
      arrival_timezone => 'America/Argentina/Buenos_Aires', arrival_time_utc => "$_->{arrival}:00Z",
      duration_minutes => 120, aircraft => fill('Invented aircraft ', $name_length),
    } } @flights],
  };
}

my @list;
for my $offer (0 .. $offers - 1) {
  my @out = direction($offer, 'EZE', $destination, '2027-01-20', 1000);
  my @back = $largest ? direction($offer, $destination, 'EZE', '2027-02-01', 3000) : ();
  my $price = 1000 + $offer;
  if ($site eq 'ignav') {
    my %one = (ignav_id => fill("stand-in-$kind-$offer-", $text_length), cabin_class => 'economy',
      has_mixed_carriers => JSON::PP::false,
      price => { amount => $price + 0.5, currency => 'USD', status => 'verified' }, outbound => leg(@out));
    $one{inbound} = leg(@back) if @back;
    push @list, \%one;
  } else {
    my %one = (providerOfferId => fill("stand-in-$site-$kind-$offer-", $largest ? 256 : 40),
      price => { amount => "$price.25", currency => 'USD' },
      bookingType => $site eq 'serpapi' ? 'REDIRECT' : 'DIRECT',
      bookingLink => fill("https://www.example.com/stand-in-$offer/", $text_length),
      slices => [slice(@out), @back ? slice(@back) : ()]);
    $one{bookingToken} = fill("stand-in-$offer-", $text_length) if $largest;
    push @list, \%one;
  }
}

my $body = encode_json(
  $site eq 'ignav'
  ? { origin => 'EZE', destination => $destination, departure_date => '2027-01-20', itineraries => \@list,
      observed_at => '2026-12-28T10:00:00Z', $largest ? (return_date => '2027-02-01') : () }
  : { provider => $name{$site}, realCall => JSON::PP::false, offers => \@list });

print encode_json({
  name => "scripts/load-test.sh: EZE to $destination, a large answer",
  priority => 1,
  persistent => JSON::PP::false,
  request => {
    method => 'POST',
    urlPath => $site eq 'ignav' ? '/api/fares/' . ($largest ? 'round-trip' : 'one-way') : '/internal/v1/offers/search',
    bodyPatterns => [
      { matchesJsonPath => { expression => '$.origin', equalTo => 'EZE' } },
      { matchesJsonPath => { expression => '$.destination', equalTo => $destination } },
    ],
  },
  response => {
    status => 200,
    # The three answers of the largest step arrive together, so that the service holds them at the same time.
    fixedDelayMilliseconds => $largest ? 1000 : 100,
    headers => { 'Content-Type' => 'application/json' },
    body => $body,
  },
});
