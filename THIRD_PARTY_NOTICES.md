# Third-party notices

## VietnameseCalendar

LunarAstronomy.java adapts https://github.com/teddyvn/VietnameseCalendar at
commit c94181d18bc3ac0b0def26ad8858b2cb5c989e01, VIECalendar.java.
Astronomical calculations are unchanged. Calendar/Date and javatuples have been
replaced with LocalDate/records; the application fixes UTC+7 and adds validation.
The forward conversion also brackets the preceding new moon when the upstream
mean-period estimate is ahead of the actual date (reproduced at 2054-05-07).
The astronomical new-moon and solar-longitude formulas are unchanged.

MIT License

Copyright (c) 2022 Phuoc Nguyen

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
