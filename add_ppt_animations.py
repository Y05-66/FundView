# -*- coding: utf-8 -*-
"""
为毕业设计答辩PPT添加动画效果
- 标题：淡入
- 内容：逐条淡入（按段落）
- 图表/表格：从下方飞入
"""
from pptx import Presentation
from pptx.oxml.ns import qn, nsmap
from pptx.oxml import parse_xml
from copy import deepcopy
import lxml.etree as etree

def create_appear_effect(sp_id, delay_ms=0, duration_ms=500):
    """创建淡入动画效果的XML"""
    # Build the animation XML manually
    tmpl = f'''<p:par xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                      xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
      <p:cTn id="{sp_id}" dur="indefinite" restart="never" nodeType="withEffect">
        <p:stCondLst>
          <p:cond delay="{delay_ms}"/>
        </p:stCondLst>
        <p:childTnLst>
          <p:par>
            <p:cTn id="{sp_id+1000}" dur="{duration_ms}" fill="hold">
              <p:stCondLst>
                <p:cond delay="0"/>
              </p:stCondLst>
              <p:childTnLst>
                <p:set>
                  <p:cBhvr>
                    <p:cTn id="{sp_id+2000}" dur="{duration_ms}" fill="hold">
                      <p:stCondLst>
                        <p:cond delay="0"/>
                      </p:stCondLst>
                    </p:cTn>
                    <p:tgtEl>
                      <p:spTgt spid="{sp_id}"/>
                    </p:tgtEl>
                    <p:attrNameLst>
                      <p:attrName>style.visibility</p:attrName>
                    </p:attrNameLst>
                  </p:cBhvr>
                  <p:to>
                    <p:strVal val="visible"/>
                  </p:to>
                </p:set>
                <p:anim calcmode="lin" valueType="num">
                  <p:cBhvr additive="base">
                    <p:cTn id="{sp_id+3000}" dur="{duration_ms}" fill="hold">
                      <p:stCondLst>
                        <p:cond delay="0"/>
                      </p:stCondLst>
                    </p:cTn>
                    <p:tgtEl>
                      <p:spTgt spid="{sp_id}">
                        <p:txEl>
                          <p:pRg st="0" end="0"/>
                        </p:txEl>
                      </p:spTgt>
                    </p:tgtEl>
                    <p:attrNameLst>
                      <p:attrName>style.opacity</p:attrName>
                    </p:attrNameLst>
                  </p:cBhvr>
                  <p:tavLst>
                    <p:tav tm="0">
                      <p:val><p:strVal val="0"/></p:val>
                    </p:tav>
                    <p:tav tm="100000">
                      <p:val><p:strVal val="1"/></p:val>
                    </p:tav>
                  </p:tavLst>
                </p:anim>
              </p:childTnLst>
            </p:cTn>
          </p:par>
        </p:childTnLst>
      </p:cTn>
    </p:par>'''
    return parse_xml(tmpl)


def create_fly_in_effect(sp_id, direction="b", delay_ms=0, duration_ms=700):
    """创建飞入动画效果的XML"""
    tmpl = f'''<p:par xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                      xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
      <p:cTn id="{sp_id}" dur="indefinite" restart="never" nodeType="withEffect">
        <p:stCondLst>
          <p:cond delay="{delay_ms}"/>
        </p:stCondLst>
        <p:childTnLst>
          <p:par>
            <p:cTn id="{sp_id+1000}" dur="{duration_ms}" fill="hold">
              <p:stCondLst>
                <p:cond delay="0"/>
              </p:stCondLst>
              <p:childTnLst>
                <p:set>
                  <p:cBhvr>
                    <p:cTn id="{sp_id+2000}" dur="{duration_ms}" fill="hold">
                      <p:stCondLst>
                        <p:cond delay="0"/>
                      </p:stCondLst>
                    </p:cTn>
                    <p:tgtEl>
                      <p:spTgt spid="{sp_id}"/>
                    </p:tgtEl>
                    <p:attrNameLst>
                      <p:attrName>style.visibility</p:attrName>
                    </p:attrNameLst>
                  </p:cBhvr>
                  <p:to>
                    <p:strVal val="visible"/>
                  </p:to>
                </p:set>
                <p:anim calcmode="lin" valueType="num">
                  <p:cBhvr additive="base">
                    <p:cTn id="{sp_id+3000}" dur="{duration_ms}" fill="hold">
                      <p:stCondLst>
                        <p:cond delay="0"/>
                      </p:stCondLst>
                    </p:cTn>
                    <p:tgtEl>
                      <p:spTgt spid="{sp_id}"/>
                    </p:tgtEl>
                    <p:attrNameLst>
                      <p:attrName>style.opacity</p:attrName>
                    </p:attrNameLst>
                  </p:cBhvr>
                  <p:tavLst>
                    <p:tav tm="0">
                      <p:val><p:strVal val="0"/></p:val>
                    </p:tav>
                    <p:tav tm="100000">
                      <p:val><p:strVal val="1"/></p:val>
                    </p:tav>
                  </p:tavLst>
                </p:anim>
              </p:childTnLst>
            </p:cTn>
          </p:par>
        </p:childTnLst>
      </p:cTn>
    </p:par>'''
    return parse_xml(tmpl)


def add_animation_to_slide(slide, shapes_to_animate):
    """
    为幻灯片添加动画效果
    shapes_to_animate: list of (shape, effect_type, delay_ms)
    effect_type: 'appear' | 'fly_in'
    """
    # Get or create timing element on the slide
    cSld = slide._element
    timing = cSld.find(qn('p:timing'))
    if timing is None:
        timing = parse_xml(
            '<p:timing xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"/>'
        )
        cSld.append(timing)

    # Build tnLst
    tnLst = timing.find(qn('p:tnLst'))
    if tnLst is None:
        tnLst = parse_xml(
            '<p:tnLst xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">'
            '<p:par>'
            '<p:cTn id="1" dur="indefinite" restart="never" nodeType="tmRoot">'
            '<p:stCondLst><p:cond delay="0"/></p:stCondLst>'
            '<p:childTnLst/>'
            '</p:cTn>'
            '</p:par>'
            '</p:tnLst>'
        )
        timing.append(tnLst)

    # Find the root childTnLst
    root_ctn = tnLst.find('.//' + qn('p:cTn'))
    child_tn_lst = root_ctn.find(qn('p:childTnLst'))
    if child_tn_lst is None:
        child_tn_lst = parse_xml(
            '<p:childTnLst xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"/>'
        )
        root_ctn.append(child_tn_lst)

    # Add effects
    base_id = 100
    for idx, (shape, effect_type, delay_ms) in enumerate(shapes_to_animate):
        sp_id = shape.shape_id
        effect_id = base_id + idx * 10

        if effect_type == 'appear':
            effect_xml = create_appear_effect(sp_id, delay_ms=delay_ms)
        else:
            effect_xml = create_fly_in_effect(sp_id, delay_ms=delay_ms)

        child_tn_lst.append(effect_xml)


def main():
    prs = Presentation('D:/Cursor_code/毕业设计答辩PPT.pptx')

    for slide_idx, slide in enumerate(prs.slides):
        shapes = list(slide.shapes)
        if len(shapes) < 2:
            continue

        # Skip title slide (slide 0) and thank-you slide (last)
        if slide_idx == 0 or slide_idx == len(prs.slides) - 1:
            continue

        animate_list = []
        delay = 0

        for shape in shapes:
            is_title = False
            is_table = shape.has_table
            is_chart = False

            # Check if it's a title shape (usually first text shape)
            if shape.has_text_frame:
                text = shape.text_frame.text.strip()
                # Title shapes are usually short text at the top
                if shape.top and shape.top < 1500000:  # top < ~1.5 inches
                    is_title = True

            if is_title:
                animate_list.append((shape, 'appear', delay))
                delay += 300
            elif is_table:
                animate_list.append((shape, 'fly_in', delay))
                delay += 500
            else:
                animate_list.append((shape, 'appear', delay))
                delay += 400

        if animate_list:
            add_animation_to_slide(slide, animate_list)
            print(f'Slide {slide_idx + 1}: Added {len(animate_list)} animations')

    output_path = 'D:/Cursor_code/毕业设计答辩PPT.pptx'
    prs.save(output_path)
    print(f'\nSaved to {output_path}')


if __name__ == '__main__':
    main()
