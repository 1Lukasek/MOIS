import { useState, type PointerEvent } from "react";

/** One violet series per chart, so no legend: the heading of the card names it. */

const number = (value: number) => value.toLocaleString("cs-CZ", { maximumFractionDigits: 2 });
const dayNumber = (date: string) => Date.parse(`${date}T00:00:00Z`) / 86_400_000;
const dayLabel = (date: string) => `${Number(date.slice(8, 10))}. ${Number(date.slice(5, 7))}.`;

/** Bottom, middle and top gridline: whole numbers around min..max with a little air. */
function gridValues(min: number, max: number): [number, number, number] {
  const pad = Math.max((max - min) * 0.1, 0.5);
  const low = Math.max(0, Math.floor(min - pad));
  const high = Math.ceil(max + pad);
  return [low, (low + high) / 2, high];
}

/** The reading at the pointer or the focused mark, placed so it stays inside the plot. */
function Tooltip({ x, y, value, label }: { x: number; y: number; value: string; label: string }) {
  return (
    <div className="plot-tip" style={{ left: `${x}%`, top: `${y}%`, transform: `translate(${-x}%, calc(-100% - 10px))` }}>
      <strong>{value}</strong>
      <span>{label}</span>
    </div>
  );
}

/**
 * A value over time: points are placed by their date between from and to. Hovering reads the nearest point, the dots
 * can be focused with the keyboard, and a hidden table lists every value.
 */
export function LineChart({
  points,
  from,
  to,
  unit,
  title,
  goal = null,
}: {
  points: { date: string; value: number }[];
  from: string;
  to: string;
  unit: string;
  title: string;
  goal?: number | null;
}) {
  const [active, setActive] = useState<number | null>(null);
  const values = points.map((point) => point.value);
  // A goal far from every value would flatten the line, so it is drawn only when it is within 5 of them.
  const target = goal !== null && goal >= Math.min(...values) - 5 && goal <= Math.max(...values) + 5 ? goal : null;
  const scale = target === null ? values : [...values, target];
  const grid = gridValues(Math.min(...scale), Math.max(...scale));
  const [low, , high] = grid;
  const span = Math.max(1, dayNumber(to) - dayNumber(from));
  const x = (date: string) => ((dayNumber(date) - dayNumber(from)) / span) * 100;
  const y = (value: number) => ((high - value) / (high - low)) * 100;
  const line = points.map((point, index) => `${index ? "L" : "M"}${x(point.date)} ${y(point.value)}`).join(" ");
  const shown = active !== null ? points[active] : undefined;
  // The ends of the axis carry their years once it crosses New Year.
  const axisLabel = (date: string) => from.slice(0, 4) === to.slice(0, 4) ? dayLabel(date) : `${dayLabel(date)} ${date.slice(0, 4)}`;
  // A long series would run its dots together: then only the latest one and the one being read are drawn.
  const crowded = points.length > 12 && (x(points[points.length - 1].date) - x(points[0].date)) / (points.length - 1) < 5;

  function pick(event: PointerEvent<HTMLDivElement>) {
    const box = event.currentTarget.getBoundingClientRect();
    const at = ((event.clientX - box.left) / box.width) * 100;
    let nearest = 0;
    points.forEach((point, index) => {
      if (Math.abs(x(point.date) - at) < Math.abs(x(points[nearest].date) - at)) nearest = index;
    });
    setActive(nearest);
  }

  return (
    <figure className="chart">
      <div className="plot" onPointerMove={pick} onPointerLeave={() => setActive(null)}>
        {grid.map((value) => (
          <div className="plot-grid" key={value} style={{ top: `${y(value)}%` }}><span>{number(value)}</span></div>
        ))}
        {target !== null && (
          <div className="plot-goal" style={{ top: `${y(target)}%` }}><span>Cíl {number(target)} {unit}</span></div>
        )}
        <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
          {points.length > 1 && <>
            <path className="plot-area" d={`${line} L${x(points[points.length - 1].date)} 100 L${x(points[0].date)} 100 Z`} />
            <path className="plot-line" d={line} />
          </>}
        </svg>
        {shown && <i className="plot-cross" style={{ left: `${x(shown.date)}%` }} />}
        {points.map((point, index) => (
          <button
            type="button"
            className={crowded && index !== active && index !== points.length - 1 ? "plot-dot quiet" : "plot-dot"}
            key={point.date}
            style={{ left: `${x(point.date)}%`, top: `${y(point.value)}%` }}
            aria-label={`${dayLabel(point.date)} ${number(point.value)} ${unit}`}
            onFocus={() => setActive(index)}
            onBlur={() => setActive(null)}
          />
        ))}
        {shown && <Tooltip x={x(shown.date)} y={y(shown.value)} value={`${number(shown.value)} ${unit}`} label={dayLabel(shown.date)} />}
      </div>
      <div className="plot-axis"><span>{axisLabel(from)}</span><span>{axisLabel(to)}</span></div>
      {/* The values for screen readers. A table ignores a 1px height and would stretch the page, so a box hides it. */}
      <div className="sr-only">
        <table>
          <caption>{title}</caption>
          <tbody>
            {points.map((point) => (
              <tr key={point.date}><th scope="row">{dayLabel(point.date)}</th><td>{number(point.value)} {unit}</td></tr>
            ))}
          </tbody>
        </table>
      </div>
    </figure>
  );
}

/** Counts per period of time, one column each, from zero. detail is what the tooltip says under the count. */
export function ColumnChart({
  columns,
  title,
}: {
  columns: { key: string; label: string; value: number; detail: string }[];
  title: string;
}) {
  const [active, setActive] = useState<number | null>(null);
  const top = Math.max(1, ...columns.map((column) => column.value));
  const shown = active !== null ? columns[active] : undefined;

  return (
    <figure className="chart">
      <div className="plot" onPointerLeave={() => setActive(null)}>
        {[0, top].map((value) => (
          <div className="plot-grid" key={value} style={{ top: `${((top - value) / top) * 100}%` }}><span>{value}</span></div>
        ))}
        <div className="plot-columns">
          {columns.map((column, index) => (
            <button
              type="button"
              className="plot-column"
              key={column.key}
              aria-label={`${column.detail}: ${column.value}`}
              onPointerEnter={() => setActive(index)}
              onFocus={() => setActive(index)}
              onBlur={() => setActive(null)}
            >
              <i style={{ height: `${(column.value / top) * 100}%` }} />
            </button>
          ))}
        </div>
        {shown && (
          <Tooltip
            x={((active! + 0.5) / columns.length) * 100}
            y={((top - shown.value) / top) * 100}
            value={String(shown.value)}
            label={shown.detail}
          />
        )}
      </div>
      <div className="plot-axis">
        <span>{columns[0]?.label}</span>
        <span>{columns[columns.length - 1]?.label}</span>
      </div>
      <div className="sr-only">
        <table>
          <caption>{title}</caption>
          <tbody>
            {columns.map((column) => <tr key={column.key}><th scope="row">{column.detail}</th><td>{column.value}</td></tr>)}
          </tbody>
        </table>
      </div>
    </figure>
  );
}
