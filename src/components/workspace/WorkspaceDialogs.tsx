"use client";

import { FormEvent, useEffect, useMemo, useState } from "react";
import { Check, Clock3, Plus, Trash2, X } from "lucide-react";
import { dateInTimezone, formatDuration, localDateTimeToUtc } from "@/lib/time";
import type { AttendanceRow, ProjectRow, ShiftRow, SubjectRow, WorkspaceData } from "./types";

type EntityKind = "subject" | "shift" | "project";
type DialogProps = {
  data: WorkspaceData;
  onClose: () => void;
  onSubmit: (action: string, payload: Record<string, unknown>) => Promise<unknown>;
  onNotify: (message: string, kind?: "success" | "error") => void;
};

type BreakInput = { startAt: string; endAt: string; paid: boolean; label: string };

function isoToLocalInput(value: string | null | undefined, timezone: string) {
  if (!value) return "";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "";
  const parts = new Intl.DateTimeFormat("en-CA", { timeZone: timezone, year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).formatToParts(date);
  const values = Object.fromEntries(parts.map((part) => [part.type, part.value]));
  return `${values.year}-${values.month}-${values.day}T${values.hour}:${values.minute}`;
}

function localInputToIso(value: string, timezone: string) {
  if (!value) return null;
  const [date, time] = value.split("T");
  return localDateTimeToUtc(date, time, timezone).toISOString();
}

function Modal({ title, subtitle, children, onClose, wide = false }: { title: string; subtitle?: string; children: React.ReactNode; onClose: () => void; wide?: boolean }) {
  useEffect(() => {
    const closeOnEscape = (event: KeyboardEvent) => { if (event.key === "Escape") onClose(); };
    window.addEventListener("keydown", closeOnEscape);
    return () => window.removeEventListener("keydown", closeOnEscape);
  }, [onClose]);
  return <div className="modal-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}><div className={`app-modal ${wide ? "app-modal-wide" : ""}`} role="dialog" aria-modal="true" aria-label={title}><div className="modal-header"><div><h2>{title}</h2>{subtitle && <p>{subtitle}</p>}</div><button className="icon-button" aria-label="Close dialog" onClick={onClose}><X size={14} /></button></div>{children}</div></div>;
}

export function RecordDialog({ data, record, onClose, onSubmit, onNotify }: DialogProps & { record?: Partial<AttendanceRow> }) {
  const category = data.user.category;
  const today = dateInTimezone(new Date(), data.user.timezone);
  const [recordDate, setRecordDate] = useState(record?.recordDate ?? today);
  const [status, setStatus] = useState(String(record?.status ?? (category === "self-employed" ? "work" : "present")));
  const [subjectId, setSubjectId] = useState(record?.subjectId ?? data.subjects[0]?.id ?? "");
  const [shiftId, setShiftId] = useState(record?.shiftId ?? "");
  const [projectId, setProjectId] = useState(record?.projectId ?? "");
  const [startAt, setStartAt] = useState(isoToLocalInput(record?.startAt, data.user.timezone));
  const [endAt, setEndAt] = useState(isoToLocalInput(record?.endAt, data.user.timezone));
  const [note, setNote] = useState(record?.note ?? "");
  const [breaks, setBreaks] = useState<BreakInput[]>((record?.breakEntries ?? []).map((entry) => ({ startAt: isoToLocalInput(entry.startAt, data.user.timezone), endAt: isoToLocalInput(entry.endAt, data.user.timezone), paid: Boolean(entry.paid), label: entry.label ?? "Break" })));
  const [saving, setSaving] = useState(false);
  const options = category === "student" ? ["present", "absent", "late", "excused", "cancelled"] : category === "employee" ? ["present", "absent", "late", "half-day", "on-leave", "weekly-off", "holiday", "work-from-home"] : ["work", "rest-day", "holiday", "leave"];
  const title = record?.id ? "Edit attendance record" : category === "student" ? "Mark a class" : category === "employee" ? "Manual attendance" : "Add a work session";
  const canUseTimes = category !== "student" && ["present", "late", "half-day", "work-from-home", "work"].includes(status);
  const save = async (event: FormEvent) => {
    event.preventDefault();
    setSaving(true);
    try {
      const payload: Record<string, unknown> = { action: "record.save", category, id: record?.id, recordDate, status, note: note.trim() || null };
      if (category === "student") {
        if (!subjectId) throw new Error("Add or select a subject first.");
        payload.subjectId = subjectId;
      }
      if (category === "employee") payload.shiftId = shiftId || null;
      if (category === "self-employed") payload.projectId = projectId || null;
      if (canUseTimes) {
        payload.startAt = localInputToIso(startAt, data.user.timezone);
        payload.endAt = localInputToIso(endAt, data.user.timezone);
        if (startAt && endAt && new Date(String(payload.endAt)).getTime() < new Date(String(payload.startAt)).getTime()) throw new Error("End time must be after start time. For overnight work, choose the following end date.");
        payload.breakEntries = breaks.filter((item) => item.startAt && item.endAt).map((item) => ({ startAt: localInputToIso(item.startAt, data.user.timezone), endAt: localInputToIso(item.endAt, data.user.timezone), paid: item.paid, label: item.label || "Break" }));
      }
      if (!record?.id) payload.clientKey = crypto.randomUUID();
      await onSubmit("record.save", payload);
      onNotify(record?.id ? "Attendance record updated." : "Attendance record saved.");
      onClose();
    } catch (caught) {
      onNotify(caught instanceof Error ? caught.message : "Unable to save attendance.", "error");
    } finally { setSaving(false); }
  };
  return <Modal title={title} subtitle={category === "employee" ? "Scheduled and payable hours are saved independently; overnight shifts use your account timezone." : undefined} onClose={onClose} wide>
    <form onSubmit={save}><div className="modal-body"><div className="form-grid">
      <div className="form-field"><label htmlFor="record-date">Date</label><input id="record-date" type="date" required value={recordDate} onChange={(event) => setRecordDate(event.target.value)} /></div>
      <div className="form-field"><label htmlFor="record-status">Status</label><select id="record-status" value={status} onChange={(event) => setStatus(event.target.value)}>{options.map((option) => <option key={option} value={option}>{option.replaceAll("-", " ").replace(/^./, (letter) => letter.toUpperCase())}</option>)}</select></div>
      {category === "student" && <div className="form-field full"><label htmlFor="record-subject">Subject</label><select id="record-subject" value={subjectId} onChange={(event) => setSubjectId(event.target.value)} required><option value="">Choose a subject</option>{data.subjects.map((subject) => <option key={subject.id} value={subject.id}>{subject.name}{subject.code ? ` · ${subject.code}` : ""}</option>)}</select>{!data.subjects.length && <span className="form-hint">Create a subject from the Subjects page first.</span>}</div>}
      {category === "employee" && <div className="form-field full"><label htmlFor="record-shift">Assigned shift (optional)</label><select id="record-shift" value={shiftId} onChange={(event) => setShiftId(event.target.value)}><option value="">No shift / manual hours</option>{data.shifts.map((shift) => <option key={shift.id} value={shift.id}>{shift.name} · {shift.startTime}–{shift.endTime} · {formatDuration(shift.payableMinutes)} payable</option>)}</select></div>}
      {category === "self-employed" && <div className="form-field full"><label htmlFor="record-project">Project (optional)</label><select id="record-project" value={projectId} onChange={(event) => setProjectId(event.target.value)}><option value="">Personal / unassigned</option>{data.projects.map((project) => <option key={project.id} value={project.id}>{project.name}</option>)}</select></div>}
      {canUseTimes && <><div className="form-field"><label htmlFor="manual-start">Start time (optional)</label><input id="manual-start" type="datetime-local" value={startAt} onChange={(event) => setStartAt(event.target.value)} /></div><div className="form-field"><label htmlFor="manual-end">End time (optional)</label><input id="manual-end" type="datetime-local" value={endAt} onChange={(event) => setEndAt(event.target.value)} /><span className="form-hint">For overnight shifts, set the end on the next calendar date.</span></div></>}
      <div className="form-field full"><label htmlFor="record-note">Notes (optional)</label><textarea id="record-note" value={note} maxLength={4000} onChange={(event) => setNote(event.target.value)} placeholder="Add a short note for this entry" /></div>
    </div>
    {canUseTimes && <div className="settings-section" style={{ marginTop: 13 }}><div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", marginBottom: 9 }}><h3 style={{ margin: 0 }}>Breaks</h3><button type="button" className="app-button app-button-sm" onClick={() => setBreaks((current) => [...current, { startAt: "", endAt: "", paid: false, label: "Break" }])}><Plus size={11} /> Add break</button></div>{breaks.length ? breaks.map((item, index) => <div className="form-grid" key={index} style={{ marginBottom: 8, alignItems: "end" }}><div className="form-field"><label>Break starts</label><input type="datetime-local" value={item.startAt} onChange={(event) => setBreaks((current) => current.map((entry, at) => at === index ? { ...entry, startAt: event.target.value } : entry))} /></div><div className="form-field"><label>Break ends</label><input type="datetime-local" value={item.endAt} onChange={(event) => setBreaks((current) => current.map((entry, at) => at === index ? { ...entry, endAt: event.target.value } : entry))} /></div><label className="form-check-row"><input type="checkbox" checked={item.paid} onChange={(event) => setBreaks((current) => current.map((entry, at) => at === index ? { ...entry, paid: event.target.checked } : entry))} />Paid</label><button type="button" className="table-icon-button danger" aria-label="Remove break" onClick={() => setBreaks((current) => current.filter((_, at) => at !== index))}><Trash2 size={11} /></button></div>) : <span className="form-hint">Add any unpaid break intervals; their duration is deducted from net work time.</span>}</div>}
    {category === "employee" && record?.overtimeCalculation && <div className="settings-section"><h3>Saved overtime calculation</h3><p className="form-hint">{String(record.overtimeCalculation.display ?? record.overtimeCalculation.formula ?? "Calculated from saved actual and scheduled minutes.")}</p></div>}
    </div><div className="modal-footer"><button type="button" className="app-button" onClick={onClose}>Cancel</button><button type="submit" className="app-button app-button-primary" disabled={saving || (category === "student" && !data.subjects.length)}>{saving ? "Saving…" : "Save record"}</button></div></form>
  </Modal>;
}

export function SubjectDialog({ data, item, onClose, onSubmit, onNotify }: DialogProps & { item?: SubjectRow }) {
  const [name, setName] = useState(item?.name ?? ""); const [code, setCode] = useState(item?.code ?? ""); const [teacher, setTeacher] = useState(item?.teacher ?? ""); const [targetPercent, setTarget] = useState(item?.targetPercent ?? Number(asObject(data.user.profile).minimumAttendance ?? 75));
  const [schedule, setSchedule] = useState<Array<{ weekday: number; startTime: string; endTime: string }>>(item?.schedule.map((entry) => ({ weekday: Number(entry.weekday ?? entry.day ?? 1), startTime: entry.startTime ?? "09:00", endTime: entry.endTime ?? "10:00" })) ?? []);
  const [busy, setBusy] = useState(false);
  const save = async (event: FormEvent) => { event.preventDefault(); setBusy(true); try { if (name.trim().length < 2) throw new Error("Enter a subject name."); await onSubmit("subject.save", { id: item?.id, name, code, teacher, targetPercent, schedule }); onNotify(item ? "Subject updated." : "Subject added."); onClose(); } catch (caught) { onNotify(caught instanceof Error ? caught.message : "Unable to save subject.", "error"); } finally { setBusy(false); } };
  return <Modal title={item ? "Edit subject" : "Add a subject"} subtitle="Set an individual target and a repeatable weekly class schedule." onClose={onClose} wide><form onSubmit={save}><div className="modal-body"><div className="form-grid"><div className="form-field"><label htmlFor="subject-name">Subject name</label><input id="subject-name" required autoFocus value={name} onChange={(event) => setName(event.target.value)} placeholder="e.g. Mathematics" /></div><div className="form-field"><label htmlFor="subject-code">Subject code (optional)</label><input id="subject-code" value={code} onChange={(event) => setCode(event.target.value)} placeholder="e.g. MATH204" /></div><div className="form-field"><label htmlFor="subject-teacher">Teacher (optional)</label><input id="subject-teacher" value={teacher} onChange={(event) => setTeacher(event.target.value)} placeholder="Instructor name" /></div><div className="form-field"><label htmlFor="subject-target">Attendance target (%)</label><input id="subject-target" type="number" min="0" max="100" value={targetPercent} onChange={(event) => setTarget(Math.max(0, Math.min(100, Number(event.target.value) || 0)))} /></div></div><div className="settings-section" style={{ marginTop: 14 }}><div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}><h3 style={{ margin: 0 }}>Weekly schedule</h3><button type="button" className="app-button app-button-sm" onClick={() => setSchedule((current) => [...current, { weekday: 1, startTime: "09:00", endTime: "10:00" }])}><Plus size={11} /> Add lecture</button></div>{schedule.length ? schedule.map((entry, index) => <div className="form-grid" key={index} style={{ marginBottom: 8, alignItems: "end" }}><div className="form-field"><label>Weekday</label><select value={entry.weekday} onChange={(event) => setSchedule((current) => current.map((row, i) => i === index ? { ...row, weekday: Number(event.target.value) } : row))}>{["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"].map((day, weekday) => <option value={weekday} key={day}>{day}</option>)}</select></div><div className="form-field"><label>Start</label><input type="time" value={entry.startTime} onChange={(event) => setSchedule((current) => current.map((row, i) => i === index ? { ...row, startTime: event.target.value } : row))} /></div><div className="form-field"><label>End</label><input type="time" value={entry.endTime} onChange={(event) => setSchedule((current) => current.map((row, i) => i === index ? { ...row, endTime: event.target.value } : row))} /></div><button type="button" className="table-icon-button danger" aria-label="Remove lecture" onClick={() => setSchedule((current) => current.filter((_, i) => i !== index))}><Trash2 size={11} /></button></div>) : <span className="form-hint">No weekly schedule set. Add multiple lectures on the same day if needed.</span>}</div></div><div className="modal-footer"><button type="button" className="app-button" onClick={onClose}>Cancel</button><button type="submit" className="app-button app-button-primary" disabled={busy}>{busy ? "Saving…" : "Save subject"}</button></div></form></Modal>;
}

function asObject(value: unknown): Record<string, unknown> { return value !== null && typeof value === "object" && !Array.isArray(value) ? value as Record<string, unknown> : {}; }

export function ShiftDialog({ item, onClose, onSubmit, onNotify }: DialogProps & { item?: ShiftRow }) {
  const [name, setName] = useState(item?.name ?? ""); const [startTime, setStart] = useState(item?.startTime ?? "09:00"); const [endTime, setEnd] = useState(item?.endTime ?? "17:00"); const [payableHours, setPayableHours] = useState((item?.payableMinutes ?? 480) / 60);
  const [weekdays, setWeekdays] = useState<number[]>(item?.weekdays ?? [1, 2, 3, 4, 5]); const [breakMinutes, setBreakMinutes] = useState(Number(item?.breakRules?.[0]?.durationMinutes ?? 0)); const [breakPaid, setBreakPaid] = useState(Boolean(item?.breakRules?.[0]?.paid));
  const [method, setMethod] = useState(String(item?.overtimeRules?.method ?? "scheduled-shift")); const [earlyEligible, setEarlyEligible] = useState(Boolean(item?.overtimeRules?.earlyArrivalEligible)); const [afterEligible, setAfterEligible] = useState(item?.overtimeRules?.afterShiftEligible !== false); const [busy, setBusy] = useState(false);
  const overnight = endTime <= startTime;
  const save = async (event: FormEvent) => { event.preventDefault(); setBusy(true); try { await onSubmit("shift.save", { id: item?.id, name, startTime, endTime, payableMinutes: Math.round(payableHours * 60), weekdays, breakRules: breakMinutes > 0 ? [{ durationMinutes: breakMinutes, paid: breakPaid, label: "Scheduled break" }] : [], overtimeRules: { ...item?.overtimeRules, method, earlyArrivalEligible: earlyEligible, afterShiftEligible: afterEligible } }); onNotify(item ? "Shift updated." : "Shift created."); onClose(); } catch (caught) { onNotify(caught instanceof Error ? caught.message : "Unable to save shift.", "error"); } finally { setBusy(false); } };
  return <Modal title={item ? "Edit shift" : "Create a shift"} subtitle="Overnight shifts are treated as one continuous shift. Payable hours are independent of clock duration." onClose={onClose} wide><form onSubmit={save}><div className="modal-body"><div className="form-grid"><div className="form-field"><label htmlFor="shift-name">Shift name</label><input id="shift-name" required value={name} onChange={(event) => setName(event.target.value)} placeholder="e.g. General Shift" /></div><div className="form-field"><label htmlFor="shift-payable">Scheduled payable hours</label><input id="shift-payable" type="number" required min="0.25" max="24" step="0.25" value={payableHours} onChange={(event) => setPayableHours(Math.max(.25, Number(event.target.value) || .25))} /><span className="form-hint">Set payable work time after your break policy.</span></div><div className="form-field"><label htmlFor="shift-start">Start time</label><input id="shift-start" type="time" required value={startTime} onChange={(event) => setStart(event.target.value)} /></div><div className="form-field"><label htmlFor="shift-end">End time</label><input id="shift-end" type="time" required value={endTime} onChange={(event) => setEnd(event.target.value)} /><span className="form-hint">{overnight ? "Overnight: end is on the following local day." : "End is on the same local day as start."}</span></div><div className="form-field"><label htmlFor="shift-break">Scheduled break duration (minutes)</label><input id="shift-break" type="number" min="0" max="600" value={breakMinutes} onChange={(event) => setBreakMinutes(Math.max(0, Number(event.target.value) || 0))} /></div><div className="form-field"><label className="form-check-row" style={{ marginTop: 18 }}><input type="checkbox" checked={breakPaid} onChange={(event) => setBreakPaid(event.target.checked)} />Scheduled break is paid</label><span className="form-hint">This rule is a template; actual break sessions are recorded separately.</span></div></div><div className="settings-section" style={{ marginTop: 13 }}><h3>Weekday assignment</h3><div style={{ display: "flex", flexWrap: "wrap", gap: 12 }}>{["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"].map((day, index) => <label key={day} className="form-check-row"><input type="checkbox" checked={weekdays.includes(index)} onChange={(event) => setWeekdays((current) => event.target.checked ? [...current, index].sort() : current.filter((value) => value !== index))} />{day}</label>)}</div><span className="form-hint">Choose which weekdays this shift usually covers. A user can still select a temporary shift when checking in.</span></div><div className="settings-section"><h3>Shift overtime overrides</h3><div className="form-grid"><div className="form-field"><label htmlFor="shift-ot-method">Calculation method</label><select id="shift-ot-method" value={method} onChange={(event) => setMethod(event.target.value)}><option value="scheduled-shift">Scheduled shift</option><option value="daily-threshold">Daily threshold</option><option value="weekly-threshold">Weekly threshold</option></select></div><label className="form-check-row"><input type="checkbox" checked={earlyEligible} onChange={(event) => setEarlyEligible(event.target.checked)} />Early arrival is eligible</label><label className="form-check-row"><input type="checkbox" checked={afterEligible} onChange={(event) => setAfterEligible(event.target.checked)} />After-shift work is eligible</label></div><span className="form-hint">Other limits, rounding, holiday rules, and approval preferences come from your account overtime settings.</span></div></div><div className="modal-footer"><button type="button" className="app-button" onClick={onClose}>Cancel</button><button type="submit" className="app-button app-button-primary" disabled={busy}>{busy ? "Saving…" : "Save shift"}</button></div></form></Modal>;
}

export function ProjectDialog({ item, onClose, onSubmit, onNotify }: DialogProps & { item?: ProjectRow }) {
  const [name, setName] = useState(item?.name ?? ""); const [client, setClient] = useState(item?.client ?? ""); const [color, setColor] = useState(item?.color ?? "#3b7d68"); const [active, setActive] = useState(item?.active ?? true); const [busy, setBusy] = useState(false);
  const save = async (event: FormEvent) => { event.preventDefault(); setBusy(true); try { await onSubmit("project.save", { id: item?.id, name, client, color, active }); onNotify(item ? "Project updated." : "Project created."); onClose(); } catch (caught) { onNotify(caught instanceof Error ? caught.message : "Unable to save project.", "error"); } finally { setBusy(false); } };
  return <Modal title={item ? "Edit project" : "Add a project"} subtitle="Use projects to understand where your independent work time goes." onClose={onClose}><form onSubmit={save}><div className="modal-body"><div className="form-grid"><div className="form-field full"><label htmlFor="project-name">Project name</label><input id="project-name" required value={name} onChange={(event) => setName(event.target.value)} /></div><div className="form-field"><label htmlFor="project-client">Client (optional)</label><input id="project-client" value={client} onChange={(event) => setClient(event.target.value)} /></div><div className="form-field"><label htmlFor="project-color">Project colour</label><input id="project-color" type="color" value={color} onChange={(event) => setColor(event.target.value)} /></div><label className="form-check-row"><input type="checkbox" checked={active} onChange={(event) => setActive(event.target.checked)} />Active project</label></div></div><div className="modal-footer"><button type="button" className="app-button" onClick={onClose}>Cancel</button><button type="submit" className="app-button app-button-primary" disabled={busy}>{busy ? "Saving…" : "Save project"}</button></div></form></Modal>;
}

export function BulkMarkDialog({ data, onClose, onSubmit, onNotify }: DialogProps) {
  const [subjectId, setSubjectId] = useState(data.subjects[0]?.id ?? ""); const [from, setFrom] = useState(dateInTimezone(new Date(), data.user.timezone)); const [through, setThrough] = useState(dateInTimezone(new Date(), data.user.timezone)); const [status, setStatus] = useState("present"); const [selectedDays, setSelectedDays] = useState<number[]>([1, 2, 3, 4, 5]); const [busy, setBusy] = useState(false);
  const { dates: classDates, hasMoreClassDates } = useMemo(() => {
    if (!from || !through || through < from) return { dates: [], hasMoreClassDates: false };
    const list: string[] = [];
    let date = from;
    while (date <= through && list.length < 61) {
      const weekday = new Date(`${date}T12:00:00Z`).getUTCDay();
      if (selectedDays.includes(weekday)) list.push(date);
      date = new Date(new Date(`${date}T12:00:00Z`).getTime() + 86_400_000).toISOString().slice(0, 10);
    }
    return { dates: list.slice(0, 60), hasMoreClassDates: list.length > 60 };
  }, [from, through, selectedDays]);
  const save = async (event: FormEvent) => { event.preventDefault(); setBusy(true); try { if (!subjectId) throw new Error("Choose a subject."); const entries = classDates.map((recordDate) => ({ recordDate, status, clientKey: crypto.randomUUID() })); const result = await onSubmit("student.bulk-mark", { subjectId, entries }); onNotify(`${Number((result as { saved?: number })?.saved ?? entries.length)} classes marked.`); onClose(); } catch (caught) { onNotify(caught instanceof Error ? caught.message : "Unable to mark classes.", "error"); } finally { setBusy(false); } };
  return <Modal title="Bulk mark classes" subtitle="Mark selected weekdays within a date range. Existing dates are updated rather than duplicated." onClose={onClose} wide><form onSubmit={save}><div className="modal-body"><div className="form-grid"><div className="form-field full"><label htmlFor="bulk-subject">Subject</label><select id="bulk-subject" required value={subjectId} onChange={(event) => setSubjectId(event.target.value)}>{data.subjects.map((subject) => <option key={subject.id} value={subject.id}>{subject.name}</option>)}</select></div><div className="form-field"><label htmlFor="bulk-from">From</label><input id="bulk-from" type="date" required value={from} onChange={(event) => setFrom(event.target.value)} /></div><div className="form-field"><label htmlFor="bulk-to">Through</label><input id="bulk-to" type="date" required value={through} onChange={(event) => setThrough(event.target.value)} /></div><div className="form-field full"><label htmlFor="bulk-status">Status</label><select id="bulk-status" value={status} onChange={(event) => setStatus(event.target.value)}><option value="present">Present</option><option value="absent">Absent</option><option value="late">Late</option><option value="excused">Excused / on leave</option><option value="cancelled">Cancelled</option></select></div></div><div className="settings-section"><h3>Include these weekdays</h3><div style={{ display: "flex", flexWrap: "wrap", gap: 12 }}>{["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"].map((day, index) => <label className="form-check-row" key={day}><input type="checkbox" checked={selectedDays.includes(index)} onChange={(event) => setSelectedDays((current) => event.target.checked ? [...current, index].sort() : current.filter((d) => d !== index))} />{day}</label>)}</div><p className="form-hint" style={{ marginTop: 8 }}>{classDates.length} selected dates · maximum 60 per submission. {hasMoreClassDates ? "Only the first 60 are included; narrow the date range and submit the remaining dates separately. " : ""}Cancelled classes remain excluded from attendance calculations.</p></div></div><div className="modal-footer"><button type="button" className="app-button" onClick={onClose}>Cancel</button><button type="submit" className="app-button app-button-primary" disabled={busy || !classDates.length}>{busy ? "Saving…" : `Mark ${classDates.length} classes`}</button></div></form></Modal>;
}

export function EntityDialog({ data, kind, item, onClose, onSubmit, onNotify }: DialogProps & { kind: EntityKind; item?: SubjectRow | ShiftRow | ProjectRow }) {
  if (kind === "subject") return <SubjectDialog data={data} item={item as SubjectRow | undefined} onClose={onClose} onSubmit={onSubmit} onNotify={onNotify} />;
  if (kind === "shift") return <ShiftDialog data={data} item={item as ShiftRow | undefined} onClose={onClose} onSubmit={onSubmit} onNotify={onNotify} />;
  return <ProjectDialog data={data} item={item as ProjectRow | undefined} onClose={onClose} onSubmit={onSubmit} onNotify={onNotify} />;
}
