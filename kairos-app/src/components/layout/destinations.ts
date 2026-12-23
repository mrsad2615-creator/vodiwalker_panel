import {
  BarChart3,
  BellRinging,
  BookOpen,
  CalendarDays,
  CheckSquare,
  Flame,
  Folder as FolderOpen,
  Home,
  Lightning,
  NotePencil,
  Settings,
  Sparkles,
  Target,
  Timer,
  type PhosphorIcon,
} from '@/components/ui/icons';
import type { NavTab } from '@/types/domain';

export interface Destination {
  id: NavTab;
  label: string;
  hint: string;
  icon: PhosphorIcon;
}

/**
 * Every room of the app, in menu order: one table read by the shell (dock and
 * "more" sheet) and by Settings (the dock editor), so a room's name and icon
 * can never differ between the two.
 */
export const DESTINATIONS: Destination[] = [
  { id: 'dashboard', label: 'خانه', hint: 'نمای کلی روز', icon: Home },
  { id: 'planner', label: 'برنامه‌ریز', hint: 'نقشهٔ هفتگی و ظرفیت واقعی روز', icon: Target },
  { id: 'assistant', label: 'دستیار', hint: 'پرسش و فرمان‌های کایروس', icon: Sparkles },
  { id: 'tasks', label: 'وظایف', hint: 'کارها و اولویت‌ها', icon: CheckSquare },
  { id: 'journal', label: 'ژورنال', hint: 'روزنگار امروز و لحظه‌ها', icon: NotePencil },
  { id: 'reminders', label: 'یادآورها', hint: 'یادآوری‌ها، ساعت سکوت و تاریخچه', icon: BellRinging },
  { id: 'habits', label: 'عادت‌ها', hint: 'عادت‌ها و پیگیری', icon: Flame },
  { id: 'focus', label: 'تمرکز', hint: 'زمان‌سنج و فضای صوتی', icon: Timer },
  { id: 'motivation', label: 'بینش سیاسی', hint: 'قدرت، ذهن و کنش جمعی', icon: Lightning },
  { id: 'projects', label: 'پروژه‌ها', hint: 'هدف ← پروژه ← مرحله ← کار', icon: FolderOpen },
  { id: 'calendar', label: 'تقویم', hint: 'نمای ماهانه شمسی و برنامه‌ی روز', icon: CalendarDays },
  { id: 'analytics', label: 'تحلیل عملکرد', hint: 'روند، گزارش ماهانه و سالانه', icon: BarChart3 },
  { id: 'settings', label: 'تنظیمات', hint: 'پروفایل، یادآوری و پشتیبان‌گیری', icon: Settings },
  { id: 'knowledge', label: 'خزانه دانش', hint: 'یادداشت‌های محلی و برچسب‌ها', icon: BookOpen },
];
