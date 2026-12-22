import { inject, Injectable, Provider } from '@angular/core';
import { DateAdapter, MAT_DATE_FORMATS, MatDateFormats } from '@angular/material/core';
import { formatDate } from '../../shared/format/formats';
import { TODAY } from '../../shared/format/today';
import {
  addDays,
  CalendarDate,
  fromIso,
  localDay,
  MONTH_NAMES,
  readTypedDate,
  toIso,
} from '../../shared/search/calendar-date';

/** What the date picker gets for a text that is no date. An empty field is `null`, so the two are told apart. */
const UNREADABLE: CalendarDate = { year: Number.NaN, month: Number.NaN, day: Number.NaN };

const DAY_INITIALS = ['S', 'M', 'T', 'W', 'T', 'F', 'S'];
const DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

/**
 * Lets Material's date picker work with calendar dates that have no time zone, and read only the two typed forms of
 * R2. Material's own adapter would read "03/04/2027" as 4 March.
 */
@Injectable()
export class CalendarDateAdapter extends DateAdapter<CalendarDate> {
  private readonly now = inject(TODAY);

  getYear(date: CalendarDate): number {
    return date.year;
  }

  /** Material counts months from 0. */
  getMonth(date: CalendarDate): number {
    return date.month - 1;
  }

  getDate(date: CalendarDate): number {
    return date.day;
  }

  getDayOfWeek(date: CalendarDate): number {
    return new Date(Date.UTC(date.year, date.month - 1, date.day)).getUTCDay();
  }

  getMonthNames(): string[] {
    return [...MONTH_NAMES];
  }

  getDateNames(): string[] {
    return Array.from({ length: 31 }, (_, i) => String(i + 1));
  }

  getDayOfWeekNames(style: 'long' | 'short' | 'narrow'): string[] {
    return style === 'narrow'
      ? DAY_INITIALS
      : DAY_NAMES.map((name) => (style === 'short' ? name.slice(0, 3) : name));
  }

  getYearName(date: CalendarDate): string {
    return String(date.year);
  }

  getFirstDayOfWeek(): number {
    return 1;
  }

  getNumDaysInMonth(date: CalendarDate): number {
    return new Date(Date.UTC(date.year, date.month, 0)).getUTCDate();
  }

  clone(date: CalendarDate): CalendarDate {
    return { ...date };
  }

  createDate(year: number, month: number, day: number): CalendarDate {
    return { year, month: month + 1, day };
  }

  today(): CalendarDate {
    return localDay(this.now());
  }

  parse(value: unknown): CalendarDate | null {
    if (typeof value !== 'string' || value.trim() === '') {
      return null;
    }
    return readTypedDate(value) ?? UNREADABLE;
  }

  format(date: CalendarDate, form: unknown): string {
    return form === 'month' ? `${MONTH_NAMES[date.month - 1]} ${date.year}` : formatDate(date);
  }

  addCalendarYears(date: CalendarDate, years: number): CalendarDate {
    return this.addCalendarMonths(date, years * 12);
  }

  /** 31 January plus one month is the last day of February. */
  addCalendarMonths(date: CalendarDate, months: number): CalendarDate {
    const count = date.year * 12 + date.month - 1 + months;
    const month = { year: Math.floor(count / 12), month: (((count % 12) + 12) % 12) + 1, day: 1 };
    return { ...month, day: Math.min(date.day, this.getNumDaysInMonth(month)) };
  }

  addCalendarDays(date: CalendarDate, days: number): CalendarDate {
    return addDays(date, days);
  }

  toIso8601(date: CalendarDate): string {
    return toIso(date);
  }

  override deserialize(value: unknown): CalendarDate | null {
    return typeof value === 'string' ? fromIso(value) : super.deserialize(value);
  }

  isDateInstance(value: unknown): boolean {
    return typeof value === 'object' && value !== null && 'year' in value && 'month' in value;
  }

  isValid(date: CalendarDate): boolean {
    return !Number.isNaN(date.year);
  }

  invalid(): CalendarDate {
    return UNREADABLE;
  }
}

const FORMATS: MatDateFormats = {
  parse: { dateInput: 'date' },
  display: {
    dateInput: 'date',
    monthYearLabel: 'month',
    dateA11yLabel: 'date',
    monthYearA11yLabel: 'month',
  },
};

export function provideCalendarDates(): Provider[] {
  return [
    { provide: DateAdapter, useClass: CalendarDateAdapter },
    { provide: MAT_DATE_FORMATS, useValue: FORMATS },
  ];
}
