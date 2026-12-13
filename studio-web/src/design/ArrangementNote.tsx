/**
 * What a design has in common with another of the campaign's designs, in the studio's one sentence ("... has the same arrangement as ... at 9 of the 17 sizes").
 * It is information for choosing between designs and not a fault, so it is set in the card's quiet note register and in no warning color. A design with nothing to say has none.
 */
export function ArrangementNote({ note }: { note: string | undefined }) {
  if (note === undefined || note.trim() === '') return null
  return (
    <p className="lm-arrange" data-arrangement="">
      {note}
    </p>
  )
}
