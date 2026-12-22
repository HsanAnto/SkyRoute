import { Pipe, PipeTransform } from '@angular/core';
import { CalendarDate } from '../search/calendar-date';
import { Money } from '../search/search.model';
import { formatDate, formatDuration, formatMoney, formatShortDate, formatTime } from './formats';

/** `10 Mar 2027`, or `10 Mar` with `'short'`. */
@Pipe({ name: 'srDate' })
export class SrDatePipe implements PipeTransform {
  transform(date: CalendarDate, form: 'full' | 'short' = 'full'): string {
    return form === 'short' ? formatShortDate(date) : formatDate(date);
  }
}

/** `15:35`, the local time of the airport. */
@Pipe({ name: 'srTime' })
export class SrTimePipe implements PipeTransform {
  transform(localDateTime: string): string {
    return formatTime(localDateTime);
  }
}

/** `10h 10m`. */
@Pipe({ name: 'srDuration' })
export class SrDurationPipe implements PipeTransform {
  transform(minutes: number): string {
    return formatDuration(minutes);
  }
}

/** `USD 1,250.00`. */
@Pipe({ name: 'srMoney' })
export class SrMoneyPipe implements PipeTransform {
  transform(money: Money): string {
    return formatMoney(money);
  }
}
