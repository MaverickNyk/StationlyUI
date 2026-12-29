/**
 * "Is the Night Tube running tonight?" from the date alone. The live line status
 * is shown next to it. No imports, so scripts/test-night-tube.mjs can run it.
 */
const HOUR = 3_600_000;

/** Nights TfL runs differently, by the date the evening starts on (MM-DD, London). */
const NO_NIGHT_TUBE = ['12-24', '12-25', '12-26'];
const CHECK_TFL = ['01-01'];
const NEW_YEARS_EVE = '12-31';

/** The evening `now` belongs to: until 05:30 it is still last night. */
function eveningOf(now) {
    const parts = Object.fromEntries(new Intl.DateTimeFormat('en-GB', {
        timeZone: 'Europe/London', weekday: 'short', month: '2-digit', day: '2-digit',
    }).formatToParts(new Date(now.getTime() - 5.5 * HOUR)).map((p) => [p.type, p.value]));
    return { weekday: parts.weekday, date: `${parts.month}-${parts.day}` };
}

/** The night itself, 23:00 to 05:30 London time: the one under way, or tonight's. */
function nightOf(now) {
    const [h, m] = new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/London', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
        .format(now).split(':').map(Number);
    const untilEnd = (5.5 - (h + m / 60) + 24) % 24 || 24;
    const end = new Date(now.getTime() + untilEnd * HOUR);
    return { start: new Date(end.getTime() - 6.5 * HOUR), end };
}

/**
 * @param {Date} now
 * @param {Array|null} strikeWindows null when the strikes feed could not be read
 * @param {{ tone: string, disrupted: number, total: number }} live the lines right now
 * @returns {{ tone: 'green'|'amber'|'red', headline: string }}
 */
export function nightTubeTonight(now = new Date(), strikeWindows = [], live = { tone: 'green', disrupted: 0, total: 0 }) {
    const { weekday, date } = eveningOf(now);
    const newYear = date === NEW_YEARS_EVE;
    if (NO_NIGHT_TUBE.includes(date)) return { tone: 'amber', headline: 'No Night Tube tonight because of Christmas' };
    if (!newYear && weekday !== 'Fri' && weekday !== 'Sat') {
        return { tone: 'amber', headline: 'No Night Tube tonight. It runs on Friday and Saturday nights' };
    }

    const night = nightOf(now);
    const strike = (strikeWindows || []).some((w) => new Date(w.startsAt) < night.end && new Date(w.endsAt) > night.start);
    if (strike) {
        return { tone: 'amber', headline: `${newYear ? 'The all-night Tube' : 'Night Tube'} may not run tonight because of a Tube strike` };
    }
    if (CHECK_TFL.includes(date)) return { tone: 'amber', headline: "Night Tube may differ tonight for New Year's Day. Check TfL" };

    const plan = newYear ? "Most Tube lines are due to run all night for New Year's Eve" : 'Night Tube is scheduled tonight';
    if (!strikeWindows) return { tone: 'amber', headline: `${plan}, but we could not check for strikes` };
    if (live.disrupted > 0) {
        return { tone: live.tone, headline: `${plan}, but ${live.disrupted} of ${live.total} lines ${live.disrupted === 1 ? 'is' : 'are'} disrupted now` };
    }
    return { tone: 'green', headline: newYear ? "Yes, most Tube lines run all night tonight for New Year's Eve" : 'Yes, Night Tube is scheduled tonight' };
}
