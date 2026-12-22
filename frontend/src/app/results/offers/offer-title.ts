import {
  airlinesText,
  dayMark,
  formatMoney,
  formatTime,
  stopsText,
} from '../../shared/format/formats';
import { Offer, Slice } from '../../shared/search/search.model';

/**
 * The name of a card for screen readers: "Iberia, 15:35 to 07:45 next day, nonstop, USD 1,250.00". A round trip names
 * both ways.
 */
export function offerTitle({ slices, price, approximatePrice }: Offer): string {
  const [out, back] = slices.map(sliceTitle);
  const amount = `${formatMoney(price)}${approximatePrice ? ' approximately' : ''}`;
  return [out, ...(back ? [`return ${back}`] : []), amount].join(', ');
}

function sliceTitle(slice: Slice): string {
  const { departure } = slice.segments[0];
  const { arrival } = slice.segments[slice.segments.length - 1];
  const day = dayMark(departure, arrival);
  const times = `${formatTime(departure)} to ${formatTime(arrival)}${day ? ` ${day.spoken}` : ''}`;
  const stops = slice.stops === 0 ? 'nonstop' : stopsText(slice);
  return [airlinesText(slice), times, stops].join(', ');
}
